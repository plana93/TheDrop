package com.programminghut.pose_detection.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.google.android.material.button.MaterialButton
import android.os.Handler
import android.os.Looper
import com.programminghut.pose_detection.R
import com.programminghut.pose_detection.effects.AdaptiveFilter
import com.programminghut.pose_detection.effects.FilterManager
import com.programminghut.pose_detection.effects.FilterParameter
import com.programminghut.pose_detection.effects.RoiZone

private const val PAPER = 0xFFF2F2E9.toInt()
private const val MUTED_PAPER = 0xFFA8A8A0.toInt()
private const val ACID = 0xFF9DFF00.toInt()

/**
 * Pannello parametri filtro. Espande come la Drop Curve — un Dialog centrato
 * e sovrapposto, non un BottomSheet che scorre dal basso (docs/02 4ter).
 */
class FilterParamsBottomSheet(
    context: Context,
    private val filter: AdaptiveFilter,
    private val onParametersChanged: () -> Unit,
    private val onEditCurve: (AdaptiveFilter) -> Unit,
    private val onRemove: (AdaptiveFilter) -> Unit,
    // Separate from onParametersChanged, which also fires on every debounced slider
    // tick (docs/03 I6 deliberately excludes those from undo) — RESET is a single
    // discrete action and needs its own checkpoint.
    private val onReset: (AdaptiveFilter) -> Unit,
    // docs/03 Piano v7 K4 (punto 4): il frame reale del progetto aperto, non il
    // campione condiviso — null (comportamento invariato) quando l'Activity non ha
    // ancora un frame pronto. [realMediaPose] è già nello spazio dell'intero frame
    // (rimappato secondo la ROI del filtro, se ne ha una — vedi `detectPoseInRoi`),
    // non serve altra elaborazione qui.
    private val realMediaSource: Bitmap? = null,
    private val realMediaPose: FloatArray? = null
) {

    private val dialog: Dialog = expandedEditorDialog(context)
    private val view: View = LayoutInflater.from(context)
        .inflate(R.layout.bottom_sheet_filter_params, null)

    private val filterIconLarge: ImageView = view.findViewById(R.id.filterIconLarge)
    private val filterName: TextView = view.findViewById(R.id.filterName)
    private val filterDescription: TextView = view.findViewById(R.id.filterDescription)
    private val filterPreview: FilterPreviewView = view.findViewById(R.id.filterPreview)
    private val filterCurvePreview: DropCurveView = view.findViewById(R.id.filterCurvePreview)
    private val filterCurveTapOverlay: View = view.findViewById(R.id.filterCurveTapOverlay)
    private val parametersContainer: LinearLayout = view.findViewById(R.id.parametersContainer)
    private val resetButton: MaterialButton = view.findViewById(R.id.resetButton)
    private val removeButton: MaterialButton = view.findViewById(R.id.removeButton)
    private val closeButton: MaterialButton = view.findViewById(R.id.closeButton)
    // Handler per postare callback sul thread UI in modo sicuro
    private val uiHandler: Handler = Handler(Looper.getMainLooper())

    init {
        setupDialog()
        populateFilterInfo()
        buildParametersUI()
        setupButtons()
    }

    private fun setupDialog() {
        dialog.setContentView(view)
    }

    private fun populateFilterInfo() {
        filterIconLarge.setImageResource(filter.iconResId)
        // "Sto modificando QUESTA istanza" (docs/03 Piano v5 J4): il titolo include
        // il numero quando più istanze dello stesso tipo sono attive insieme. Un
        // prototipo di catalogo aperto dalla libreria (non ancora attivo) non è in
        // questa lista — niente numero in quel caso, non c'è ancora un'istanza.
        val sameType = FilterManager.getActiveFilters().filter { it.id == filter.id }
        val indexInStack = sameType.indexOf(filter)
        filterName.text = if (indexInStack >= 0 && sameType.size > 1) {
            "${filter.name} #${indexInStack + 1}"
        } else {
            filter.name
        }
        filterDescription.text = filter.description
        realMediaSource?.let { filterPreview.overrideSource = it }
        filterPreview.overridePose = realMediaPose
        filterPreview.filter = filter
        filterCurvePreview.setCurve(filter.curve)
    }
    
    private fun buildParametersUI() {
        parametersContainer.removeAllViews()

        // docs/03 Piano v5 J9: the four "roiRectX/Y/W/H" sliders only mean something
        // once "Rettangolo" is picked in the roiZone Choice — showing them always would
        // be exactly the unnecessary-controls clutter point 4/18 flagged. Filtered here,
        // display-only: persistence and export both read the raw `filter.parameters`
        // map directly (EditProject.captureLayers, captureFilterState), never this list.
        val roiZone = filter.parameters["roiZone"] as? FilterParameter.Choice
        // docs/03 Piano v7 K4 (punto 4): "troppa roba impilata" — un separatore
        // sottile tra un parametro e il successivo rompe la colonna continua senza
        // introdurre intestazioni di sezione (che richiederebbero raggruppare ogni
        // filtro per categoria a mano, non fatto qui). Prima del primo, mai — solo
        // *tra* i controlli mostrati.
        var isFirstVisibleParam = true
        filter.getParameters().forEach { param ->
            if (roiZone != null && roiZone.selectedIndex != RoiZone.RECT && param.key.startsWith("roiRect")) {
                return@forEach
            }
            val paramView = when (param) {
                is FilterParameter.Slider -> createSliderView(param)
                is FilterParameter.Toggle -> createToggleView(param)
                is FilterParameter.ColorRGB -> createColorView(param)
                is FilterParameter.Choice -> createChoiceView(param)
                is FilterParameter.Text -> createTextView(param)
                else -> null
            }

            paramView?.let {
                if (!isFirstVisibleParam) parametersContainer.addView(createParamDivider())
                isFirstVisibleParam = false
                parametersContainer.addView(it)
            }
        }
    }

    private fun createParamDivider(): View = View(parametersContainer.context).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
            topMargin = 4
        }
        // MUTED_PAPER's own alpha replaced with a low, subtle one — a hairline, not a
        // visible rule (mask out the existing 0xFF alpha byte, OR in 0x33 ≈ 20%).
        setBackgroundColor((MUTED_PAPER and 0x00FFFFFF) or (0x33 shl 24))
    }
    
    private fun createSliderView(param: FilterParameter.Slider): View {
        val context = parametersContainer.context
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 16, 0, 16)
        }
        
        // Label e valore corrente
        val headerLayout = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        
        val label = TextView(context).apply {
            text = param.displayName
            textSize = 16f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(PAPER)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        
        val valueText = TextView(context).apply {
            text = String.format("%.1f", param.value)
            textSize = 16f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(ACID)
            gravity = android.view.Gravity.END
        }
        
        headerLayout.addView(label)
        headerLayout.addView(valueText)
        
        // Descrizione
        val description = TextView(context).apply {
            text = param.description
            textSize = 12f
            setTextColor(MUTED_PAPER)
            setPadding(0, 4, 0, 8)
        }
        
        // SeekBar
        val seekBar = SeekBar(context).apply {
            val maxProgress = param.getMaxProgress()
            max = if (maxProgress > 0) maxProgress else 100
            progress = param.getProgress().coerceIn(0, max)
            setPadding(0, 8, 0, 0)
            
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private var updateRunnable: Runnable? = null
                
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        try {
                            param.setProgress(progress)
                            valueText.text = String.format("%.1f", param.value)
                            
                            // Cancella il callback precedente (usiamo uiHandler centrale)
                            updateRunnable?.let { uiHandler.removeCallbacks(it) }

                            // Crea nuovo callback con debouncing più aggressivo
                            updateRunnable = Runnable {
                                try {
                                    onParametersChanged()
                                } catch (e: Exception) {
                                    android.util.Log.e("FilterParams", "Error in callback: ${e.message}", e)
                                }
                            }

                            // Posta con delay di 150ms per ridurre le chiamate
                            uiHandler.postDelayed(updateRunnable!!, 150)
                        } catch (e: Exception) {
                            android.util.Log.e("FilterParams", "Error updating slider: ${e.message}", e)
                        }
                    }
                }
                
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    // Forza un aggiornamento finale quando l'utente rilascia
                    try {
                        onParametersChanged()
                    } catch (e: Exception) {
                        android.util.Log.e("FilterParams", "Error in final callback: ${e.message}", e)
                    }
                }
            })
        }
        
        layout.addView(headerLayout)
        layout.addView(description)
        layout.addView(seekBar)
        
        return layout
    }
    
    private fun createToggleView(param: FilterParameter.Toggle): View {
        val context = parametersContainer.context
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 16, 0, 16)
        }
        
        // Switch e label sulla stessa riga
        val switchLayout = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        
        val label = TextView(context).apply {
            text = param.displayName
            textSize = 16f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(PAPER)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        
        val switch = androidx.appcompat.widget.SwitchCompat(context).apply {
            isChecked = param.enabled
            setOnCheckedChangeListener { _, isChecked ->
                try {
                    param.enabled = isChecked
                    param.currentValue = isChecked
                    // Posta sul thread UI con un piccolo delay per evitare conflitti
                        uiHandler.postDelayed({
                        try {
                            onParametersChanged()
                        } catch (e: Exception) {
                            android.util.Log.e("FilterParams", "Error in toggle callback: ${e.message}", e)
                        }
                    }, 100)
                } catch (e: Exception) {
                    android.util.Log.e("FilterParams", "Error updating toggle: ${e.message}", e)
                }
            }
        }
        
        switchLayout.addView(label)
        switchLayout.addView(switch)
        
        // Descrizione
        val description = TextView(context).apply {
            text = param.description
            textSize = 12f
            setTextColor(MUTED_PAPER)
            setPadding(0, 4, 0, 0)
        }
        
        layout.addView(switchLayout)
        layout.addView(description)
        
        return layout
    }
    
    private fun createColorView(param: FilterParameter.ColorRGB): View {
        val context = parametersContainer.context
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 16, 0, 16)
        }
        
        // Label
        val label = TextView(context).apply {
            text = param.displayName
            textSize = 16f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(PAPER)
            setPadding(0, 0, 0, 8)
        }
        
        // Descrizione
        val description = TextView(context).apply {
            text = param.description
            textSize = 12f
            setTextColor(MUTED_PAPER)
            setPadding(0, 0, 0, 12)
        }
        
        // Preview colore
        val colorPreview = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                60
            )
            setBackgroundColor(param.getColor())
        }
        
        // RGB Sliders
        val rgbLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 12, 0, 0)
        }

        val channelSliders = listOf<Triple<String, Int, (Int) -> Unit>>(
            Triple("R", param.red) { value -> param.red = value },
            Triple("G", param.green) { value -> param.green = value },
            Triple("B", param.blue) { value -> param.blue = value }
        )
        channelSliders.forEach { (label, initialValue, setChannel) ->
            val slider = createColorSlider(context, label, initialValue, 255) { value ->
                try {
                    setChannel(value)
                    param.currentValue = Triple(param.red, param.green, param.blue)
                    colorPreview.setBackgroundColor(param.getColor())
                    uiHandler.postDelayed({
                        try {
                            onParametersChanged()
                        } catch (e: Exception) {
                            android.util.Log.e("FilterParams", "Error in color callback: ${e.message}", e)
                        }
                    }, 50)
                } catch (e: Exception) {
                    android.util.Log.e("FilterParams", "Error updating channel $label: ${e.message}", e)
                }
            }
            rgbLayout.addView(slider)
        }
        
        layout.addView(label)
        layout.addView(description)
        layout.addView(colorPreview)
        layout.addView(rgbLayout)
        
        return layout
    }
    
    private fun createColorSlider(
        context: Context,
        name: String,
        initialValue: Int,
        max: Int,
        onValueChange: (Int) -> Unit
    ): LinearLayout {
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 4, 0, 4)
        }
        
        val label = TextView(context).apply {
            text = "$name:"
            textSize = 14f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(PAPER)
            layoutParams = LinearLayout.LayoutParams(40, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        
        val valueText = TextView(context).apply {
            text = initialValue.toString()
            textSize = 14f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(ACID)
            gravity = android.view.Gravity.END
            layoutParams = LinearLayout.LayoutParams(50, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        
        val seekBar = SeekBar(context).apply {
            this.max = max
            progress = initialValue.coerceIn(0, max)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private var updateRunnable: Runnable? = null
                
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        try {
                            // Aggiorna il valore visualizzato immediatamente
                            valueText.text = progress.toString()
                            
                            // Cancella il callback precedente
                            updateRunnable?.let { uiHandler.removeCallbacks(it) }

                            // Crea nuovo callback con debouncing
                            updateRunnable = Runnable {
                                try {
                                    onValueChange(progress)
                                } catch (e: Exception) {
                                    android.util.Log.e("FilterParams", "Error in color callback: ${e.message}", e)
                                }
                            }

                            // Delay di 150ms per ridurre le chiamate durante lo slide
                            uiHandler.postDelayed(updateRunnable!!, 150)
                        } catch (e: Exception) {
                            android.util.Log.e("FilterParams", "Error in color slider: ${e.message}", e)
                        }
                    }
                }
                
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    // Aggiornamento finale quando rilascia
                    try {
                        onValueChange(seekBar?.progress ?: initialValue)
                    } catch (e: Exception) {
                        android.util.Log.e("FilterParams", "Error in final color update: ${e.message}", e)
                    }
                }
            })
        }
        
        layout.addView(label)
        layout.addView(seekBar)
        layout.addView(valueText)
        
        return layout
    }
    
    private fun createChoiceView(param: FilterParameter.Choice): View {
        val context = parametersContainer.context
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 16, 0, 16)
        }
        
        // Label
        val label = TextView(context).apply {
            text = param.displayName
            textSize = 16f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(PAPER)
            setPadding(0, 0, 0, 8)
        }
        
        // Descrizione
        val description = TextView(context).apply {
            text = param.description
            textSize = 12f
            setTextColor(MUTED_PAPER)
            setPadding(0, 0, 0, 8)
        }
        
        // Container per lo spinner con bordo visibile
        val spinnerContainer = FrameLayout(context).apply {
            setPadding(8, 8, 8, 8)
            setBackgroundColor(Color.parseColor("#F5F5F5"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 8
            }
        }
        
        // Spinner
        val spinner = Spinner(context).apply {
            // docs/03 Piano v5 J4: the default spinner item layout takes its text color
            // from the app theme, which here is dark/light-text — invisible on the
            // light #F5F5F5 container below it. Force dark text explicitly instead of
            // depending on a theme the container's own background contradicts.
            val arrayAdapter = object : ArrayAdapter<String>(context, android.R.layout.simple_spinner_item, param.options) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val view = super.getView(position, convertView, parent) as TextView
                    view.setTextColor(Color.BLACK)
                    return view
                }
                override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val view = super.getDropDownView(position, convertView, parent) as TextView
                    view.setTextColor(Color.BLACK)
                    view.setBackgroundColor(Color.parseColor("#F5F5F5"))
                    return view
                }
            }.apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            adapter = arrayAdapter
            
            // Imposta la selezione iniziale
            val initialIndex = param.selectedIndex.coerceIn(0, param.options.size - 1)
            setSelection(initialIndex)
            
            // Aggiungi padding per renderlo più cliccabile
            setPadding(16, 16, 16, 16)
            minimumHeight = 100
            
            android.util.Log.d("FilterParams", "Creating Choice: ${param.displayName}, options: ${param.options}, selected: $initialIndex")
            
            var isInitializing = true
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    android.util.Log.d("FilterParams", "Spinner selected: position=$position, isInit=$isInitializing, param=${param.displayName}")
                    
                    if (!isInitializing && position >= 0 && position < param.options.size) {
                        try {
                            param.selectedIndex = position
                            param.currentValue = position

                            android.util.Log.d("FilterParams", "Updated ${param.displayName} to index $position (${param.options[position]})")

                            // roiZone (J9) gates whether the roiRect* sliders below it are
                            // worth showing — rebuild immediately, no debounce, so the
                            // reveal/hide feels like a direct result of this tap.
                            if (param.key == "roiZone") {
                                buildParametersUI()
                            }

                            // Delay per evitare conflitti
                            uiHandler.postDelayed({
                                try {
                                    onParametersChanged()
                                } catch (e: Exception) {
                                    android.util.Log.e("FilterParams", "Error in choice callback: ${e.message}", e)
                                }
                            }, 100)
                        } catch (e: Exception) {
                            android.util.Log.e("FilterParams", "Error updating choice: ${e.message}", e)
                        }
                    }
                    isInitializing = false
                }
                
                override fun onNothingSelected(parent: AdapterView<*>?) {
                    android.util.Log.d("FilterParams", "Spinner nothing selected")
                }
            }
        }
        
        spinnerContainer.addView(spinner)
        
        layout.addView(label)
        layout.addView(description)
        layout.addView(spinnerContainer)

        return layout
    }

    // docs/03 Piano v7 K6: unico parametro di tipo testo libero finora (`text_overlay`
    // — cosa scrivere). Stesso schema label+descrizione+controllo degli altri, un
    // EditText al posto di uno slider/spinner.
    private fun createTextView(param: FilterParameter.Text): View {
        val context = parametersContainer.context
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 16, 0, 16)
        }

        val label = TextView(context).apply {
            text = param.displayName
            textSize = 16f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(PAPER)
            setPadding(0, 0, 0, 8)
        }

        val description = TextView(context).apply {
            text = param.description
            textSize = 12f
            setTextColor(MUTED_PAPER)
            setPadding(0, 0, 0, 8)
        }

        val editText = EditText(context).apply {
            setText(param.value)
            setTextColor(Color.BLACK) // stesso motivo di Choice sopra: contenitore chiaro fisso
            setHintTextColor(Color.DKGRAY)
            hint = "Scrivi qui..."
            setPadding(16, 16, 16, 16)
            setBackgroundColor(Color.parseColor("#F5F5F5"))
            maxLines = 3

            var updateRunnable: Runnable? = null
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    try {
                        param.value = s?.toString() ?: ""
                        param.currentValue = param.value

                        updateRunnable?.let { uiHandler.removeCallbacks(it) }
                        updateRunnable = Runnable {
                            try {
                                onParametersChanged()
                            } catch (e: Exception) {
                                android.util.Log.e("FilterParams", "Error in text callback: ${e.message}", e)
                            }
                        }
                        uiHandler.postDelayed(updateRunnable!!, 250)
                    } catch (e: Exception) {
                        android.util.Log.e("FilterParams", "Error updating text: ${e.message}", e)
                    }
                }
            })
        }

        layout.addView(label)
        layout.addView(description)
        layout.addView(editText)

        return layout
    }

    private fun setupButtons() {
        filterCurveTapOverlay.setOnClickListener {
            dialog.dismiss()
            onEditCurve(filter)
        }

        resetButton.setOnClickListener {
            onReset(filter)
            filter.resetParameters()
            buildParametersUI()
            onParametersChanged()
        }

        removeButton.setOnClickListener {
            dialog.dismiss()
            onRemove(filter)
        }

        closeButton.setOnClickListener {
            dialog.dismiss()
        }
    }
    
    fun show() {
        dialog.show()
    }
    
    fun dismiss() {
        dialog.dismiss()
    }
}
