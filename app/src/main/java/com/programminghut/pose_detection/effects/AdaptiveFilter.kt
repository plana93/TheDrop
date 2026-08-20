package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF

/**
 * Zone predefinite per limitare un filtro AI a una porzione del frame
 * (docs/03 Piano v5 J9, punto 11): niente disegno libero per l'MVP, solo
 * queste quattro opzioni — le stesse indicizzano sia il parametro `Choice`
 * mostrato in UI sia [AdaptiveFilter.roiClipRect].
 */
object RoiZone {
    const val FULL = 0
    const val LEFT = 1
    const val RIGHT = 2
    const val RECT = 3
}

/**
 * Groups filters in the effect library so the catalog can grow past a
 * handful of tiles without becoming an undifferentiated grid. Names match
 * the vocabulary already used in docs/03 ("type/edge/distort").
 */
enum class FilterCategory(val label: String) {
    POSE("POSE"),
    COLOR("COLOR"),
    TYPE("TYPE"),
    TARGET("TARGET"),
    EDGE("EDGE"),
    DISTORT("DISTORT")
}

/**
 * Classe base astratta per tutti i filtri adattivi
 * Ogni filtro può essere applicato in real-time sulla camera
 */
abstract class AdaptiveFilter(
    val id: String,
    val name: String,
    val iconResId: Int,
    val description: String,
    val category: FilterCategory
) {
    /**
     * Indicates whether this filter requires pose keypoints to operate.
     * Default is false; filters that rely on pose should override to true.
     */
    open val requiresPose: Boolean = false
    // Parametri del filtro (possono essere modificati dall'utente)
    val parameters = mutableMapOf<String, FilterParameter>()
    
    // Stato attivo/inattivo
    var isActive: Boolean = false

    /**
     * Visibilità nell'anteprima live (docs/03 Piano v7 K3, mitigazione performance
     * del fondatore): indipendente da [isActive]/dalla presenza nello stack — un
     * filtro con `isPreviewVisible = false` resta configurato (parametri, curva, ROI,
     * tutto intatto) ma salta sia il disegno sia il proprio calcolo costoso durante
     * l'editing (per un filtro AI, salta la sua inferenza di posa,
     * [AdaptiveFilter.requiresPose]). Un tap sulla card nello stack attivo lo
     * inverte. Di default un filtro spento in anteprima resta incluso in un vero
     * export — l'utente sceglie esplicitamente il contrario da un alert prima di
     * esportare, mai una divergenza silenziosa preview/export.
     */
    var isPreviewVisible: Boolean = true

    /**
     * Identità di questa istanza (docs/03 Piano v5, I4): `id` è il *tipo* di filtro
     * (condiviso da tutte le istanze, es. tutti i Kaleidoscope), `instanceId` è
     * univoco per istanza attiva — assegnato da [FilterManager.activateFilter] al
     * momento dell'attivazione, mai copiato da `clone()`. Il default `= id` copre
     * i prototipi di catalogo, mai attivati direttamente.
     */
    var instanceId: String = id

    /**
     * Registrazione continua del tocco (docs/03 H4), solo per filtri
     * [PositionableFilter]. `null` finché l'utente non registra un movimento;
     * la posizione statica dei parametri resta l'unico stato per default.
     */
    var recordedMotion: RecordedMotion? = null

    /**
     * Curva propria del filtro (docs/03 Piano v5, I3): l'energia effettiva con cui
     * questo filtro disegna è energia master × questa curva, valutata sulla stessa
     * posizione normalizzata — sostituisce la curva di layer di G3, rimossa.
     * Default FLAT (1× costante): un filtro senza curva propria si comporta
     * esattamente come oggi, nessun caso speciale altrove.
     */
    var curve: com.programminghut.pose_detection.timeline.DropCurve =
        com.programminghut.pose_detection.timeline.DropCurve.preset(com.programminghut.pose_detection.timeline.DropPreset.FLAT)

    /**
     * Applica il filtro al frame corrente
     * @param canvas Canvas su cui disegnare
     * @param bitmap Bitmap del frame corrente
     * @param poseKeypoints Array dei keypoint della posa (se disponibili)
     */
    abstract fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?)
    
    /**
     * Restituisce la lista dei parametri configurabili
     */
    fun getParameters(): List<FilterParameter> {
        return parameters.values.toList()
    }
    
    /**
     * Aggiorna un parametro
     */
    fun updateParameter(key: String, value: Any) {
        when (val parameter = parameters[key]) {
            is FilterParameter.Slider -> (value as? Number)?.toFloat()?.let {
                parameter.value = it.coerceIn(parameter.min, parameter.max)
                parameter.currentValue = parameter.value
            }
            is FilterParameter.Toggle -> (value as? Boolean)?.let {
                parameter.enabled = it
                parameter.currentValue = it
            }
            is FilterParameter.ColorRGB -> {
                @Suppress("UNCHECKED_CAST")
                (value as? Triple<Int, Int, Int>)?.let {
                    parameter.red = it.first.coerceIn(0, 255)
                    parameter.green = it.second.coerceIn(0, 255)
                    parameter.blue = it.third.coerceIn(0, 255)
                    parameter.currentValue = Triple(parameter.red, parameter.green, parameter.blue)
                }
            }
            is FilterParameter.Choice -> (value as? Number)?.toInt()?.let {
                parameter.selectedIndex = it.coerceIn(0, parameter.options.lastIndex)
                parameter.currentValue = parameter.selectedIndex
            }
            is FilterParameter.Text -> (value as? String)?.let {
                parameter.value = it
                parameter.currentValue = it
            }
            null -> Unit
        }
    }
    
    /**
     * Resetta tutti i parametri ai valori di default
     */
    fun resetParameters() {
        parameters.values.forEach { it.reset() }
    }

    /**
     * Opt-in per i filtri AI (docs/03 Piano v5 J9, punto 11): registra i parametri
     * per limitare l'effetto a una zona del frame invece che sempre all'intero
     * frame. Chiamare dall'`init` del filtro; [roiClipRect] legge questi stessi
     * parametri per calcolare il rettangolo di clip.
     */
    protected fun registerRoiZoneParameters() {
        parameters["roiZone"] = FilterParameter.Choice(
            "roiZone", "Zona (ROI)", "Limita l'effetto a una zona del frame", RoiZone.FULL,
            listOf("Intero frame", "Metà sinistra", "Metà destra", "Rettangolo")
        )
        parameters["roiRectX"] = FilterParameter.Slider(
            "roiRectX", "Rettangolo: X", "Centro orizzontale normalizzato", 0.5f, 0f, 1f, 0.01f
        )
        parameters["roiRectY"] = FilterParameter.Slider(
            "roiRectY", "Rettangolo: Y", "Centro verticale normalizzato", 0.5f, 0f, 1f, 0.01f
        )
        parameters["roiRectW"] = FilterParameter.Slider(
            "roiRectW", "Rettangolo: largh.", "Larghezza normalizzata", 0.5f, 0.1f, 1f, 0.05f
        )
        parameters["roiRectH"] = FilterParameter.Slider(
            "roiRectH", "Rettangolo: alt.", "Altezza normalizzata", 0.5f, 0.1f, 1f, 0.05f
        )
    }

    /**
     * Rettangolo ROI selezionato, in coordinate pixel del bitmap corrente — `null`
     * per "Intero frame" (nessuna zona da ritagliare) o per un filtro che non ha
     * chiamato [registerRoiZoneParameters]. Doppio uso (docs/03 Piano v7 K3): i tre
     * filtri con `requiresPose` lo usano internamente per `canvas.clipRect()` in
     * disegno; `FilterManager`/l'export lo usano da fuori (per questo `internal`, non
     * `protected`) per ritagliare *l'input al modello* prima di rilevare la posa —
     * la ROI restringe cosa il modello analizza, non solo dove il filtro disegna.
     */
    internal fun roiClipRect(bitmapWidth: Int, bitmapHeight: Int): RectF? {
        val zone = parameters["roiZone"] as? FilterParameter.Choice ?: return null
        return when (zone.selectedIndex) {
            RoiZone.LEFT -> RectF(0f, 0f, bitmapWidth / 2f, bitmapHeight.toFloat())
            RoiZone.RIGHT -> RectF(bitmapWidth / 2f, 0f, bitmapWidth.toFloat(), bitmapHeight.toFloat())
            RoiZone.RECT -> {
                val cx = (parameters["roiRectX"] as FilterParameter.Slider).value * bitmapWidth
                val cy = (parameters["roiRectY"] as FilterParameter.Slider).value * bitmapHeight
                val w = (parameters["roiRectW"] as FilterParameter.Slider).value * bitmapWidth
                val h = (parameters["roiRectH"] as FilterParameter.Slider).value * bitmapHeight
                RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
            }
            else -> null
        }
    }

    /** Copy serialized values into the target's own parameter instances. */
    protected fun copyParametersTo(target: AdaptiveFilter) {
        parameters.forEach { (key, sourceParameter) ->
            target.parameters[key]?.deserialize(sourceParameter.serialize())
        }
        target.isActive = isActive
        target.isPreviewVisible = isPreviewVisible
        target.curve = curve // DropCurve is effectively immutable (private constructor), safe to share
    }
    
    /**
     * Crea una copia del filtro (per poter avere istanze multiple con parametri diversi)
     */
    abstract fun clone(): AdaptiveFilter
}

/**
 * Rappresenta un parametro configurabile di un filtro
 */
sealed class FilterParameter(
    val key: String,
    val displayName: String,
    val description: String,
    open var currentValue: Any,
    val defaultValue: Any
) {
    abstract fun serialize(): String
    abstract fun deserialize(serialized: String)
    fun reset() {
        when (this) {
            is Slider -> value = paramDefaultValue
            is Toggle -> enabled = paramDefaultValue
            is ColorRGB -> {
                red = paramDefaultValue.first
                green = paramDefaultValue.second
                blue = paramDefaultValue.third
            }
            is Choice -> selectedIndex = paramDefaultValue
            is Text -> value = paramDefaultValue
        }
        currentValue = defaultValue
    }

    /**
     * Parametro numerico con slider (SeekBar)
     */
    data class Slider(
        val paramKey: String,
        val paramDisplayName: String,
        val paramDescription: String,
        var value: Float,
        val min: Float,
        val max: Float,
        val step: Float = 1f,
        val paramDefaultValue: Float = value
    ) : FilterParameter(paramKey, paramDisplayName, paramDescription, value, paramDefaultValue) {
        override fun serialize(): String = value.toString()
        override fun deserialize(serialized: String) {
            value = (serialized.toFloatOrNull() ?: value).coerceIn(min, max)
            currentValue = value
        }
        fun getProgress(): Int = ((value - min) / step).toInt()
        fun setProgress(progress: Int) {
            value = min + (progress * step)
            currentValue = value
        }
        fun getMaxProgress(): Int = ((max - min) / step).toInt()
    }
    
    /**
     * Parametro booleano (Switch)
     */
    data class Toggle(
        val paramKey: String,
        val paramDisplayName: String,
        val paramDescription: String,
        var enabled: Boolean,
        val paramDefaultValue: Boolean = enabled
    ) : FilterParameter(paramKey, paramDisplayName, paramDescription, enabled, paramDefaultValue) {
        override fun serialize(): String = enabled.toString()
        override fun deserialize(serialized: String) {
            enabled = serialized.toBooleanStrictOrNull() ?: enabled
            currentValue = enabled
        }
    }
    
    /**
     * Parametro colore RGB
     */
    data class ColorRGB(
        val paramKey: String,
        val paramDisplayName: String,
        val paramDescription: String,
        var red: Int,
        var green: Int,
        var blue: Int,
        val paramDefaultValue: Triple<Int, Int, Int> = Triple(red, green, blue)
    ) : FilterParameter(paramKey, paramDisplayName, paramDescription, Triple(red, green, blue), paramDefaultValue) {
        override fun serialize(): String = "$red,$green,$blue"
        override fun deserialize(serialized: String) {
            val parts = serialized.split(",")
            if (parts.size == 3) {
                red = parts[0].toIntOrNull() ?: red
                green = parts[1].toIntOrNull() ?: green
                blue = parts[2].toIntOrNull() ?: blue
                currentValue = Triple(red, green, blue)
            }
        }
        fun getColor(): Int = android.graphics.Color.rgb(red, green, blue)
    }
    
    /**
     * Parametro selezione da lista (Spinner/Dropdown)
     */
    data class Choice(
        val paramKey: String,
        val paramDisplayName: String,
        val paramDescription: String,
        var selectedIndex: Int,
        val options: List<String>,
        val paramDefaultValue: Int = selectedIndex
    ) : FilterParameter(paramKey, paramDisplayName, paramDescription, selectedIndex, paramDefaultValue) {
        override fun serialize(): String = selectedIndex.toString()
        override fun deserialize(serialized: String) {
            selectedIndex = serialized.toIntOrNull()?.coerceIn(0, options.size - 1) ?: selectedIndex
            currentValue = selectedIndex
        }
        fun getSelectedOption(): String = options[selectedIndex]
    }

    /**
     * Parametro testo libero (docs/03 Piano v7 K6) — solo `TextOverlayFilter` per
     * ora. Serializzato in Base64, non come stringa grezza: la persistenza a valle
     * (`saveFilterSettings()`, `captureFilterState()`) appiattisce l'intera mappa
     * parametri in `"chiave:valore"` uniti da `|` — un contenuto testuale con `:`
     * o `|` dentro (probabile, è testo libero dell'utente) romperebbe quel
     * formato. Base64 non contiene mai né l'uno né l'altro carattere.
     *
     * `android.util.Base64.encodeToString()` restituisce `null` sotto lo stub JVM
     * di questo progetto (`unitTests.returnDefaultValues = true`) — `serialize()`/
     * `deserialize()` non sono quindi testabili in un unit test JVM, solo su device
     * (`TextOverlayRenderTest`). Stessa categoria di sorpresa già incontrata con
     * `RectF` in K3 (`RoiPoseMapperTest`).
     */
    data class Text(
        val paramKey: String,
        val paramDisplayName: String,
        val paramDescription: String,
        var value: String,
        val paramDefaultValue: String = value
    ) : FilterParameter(paramKey, paramDisplayName, paramDescription, value, paramDefaultValue) {
        override fun serialize(): String =
            android.util.Base64.encodeToString(value.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        override fun deserialize(serialized: String) {
            value = try {
                String(android.util.Base64.decode(serialized, android.util.Base64.NO_WRAP), Charsets.UTF_8)
            } catch (_: Exception) {
                value
            }
            currentValue = value
        }
    }
}
