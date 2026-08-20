package com.programminghut.pose_detection.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.programminghut.pose_detection.R
import com.programminghut.pose_detection.effects.AdaptiveFilter
import com.programminghut.pose_detection.effects.FilterManager

/**
 * Adapter per mostrare i filtri disponibili (menu sinistro). Ogni tile è un
 * *tipo* di filtro (docs/03 Piano v5 I4, docs/02 4sexies): tap aggiunge sempre
 * una nuova istanza, mai un toggle — il contatore mostra quante istanze di
 * quel tipo sono già attive, non un booleano.
 */
class AvailableFiltersAdapter(
    private var filters: List<AdaptiveFilter>,
    private val onFilterClick: (AdaptiveFilter) -> Unit,
    private val onFilterLongClick: (AdaptiveFilter) -> Unit
) : RecyclerView.Adapter<AvailableFiltersAdapter.FilterViewHolder>() {

    class FilterViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val iconView: ImageView = view.findViewById(R.id.filterIcon)
        val nameView: TextView = view.findViewById(R.id.filterName)
        val activeIndicator: TextView = view.findViewById(R.id.activeIndicator)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FilterViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_filter_icon, parent, false)
        return FilterViewHolder(view)
    }

    override fun onBindViewHolder(holder: FilterViewHolder, position: Int) {
        val filter = filters[position]

        // Imposta icona
        holder.iconView.setImageResource(filter.iconResId)
        holder.nameView.text = filter.name

        // Contatore istanze attive di questo tipo, non un booleano isActive
        // (il prototipo di catalogo non è mai lui stesso attivo, docs/03 I4).
        val activeCount = FilterManager.activeInstanceCountFor(filter.id)
        holder.activeIndicator.visibility = if (activeCount > 0) View.VISIBLE else View.GONE
        holder.activeIndicator.text = "×$activeCount"

        // Tap aggiunge sempre una nuova istanza — la rimozione si fa dallo stack.
        holder.itemView.setOnClickListener {
            onFilterClick(filter)
        }

        // Long click per aprire parametri
        holder.itemView.setOnLongClickListener {
            onFilterLongClick(filter)
            true
        }

        holder.itemView.alpha = if (activeCount > 0) 1f else 0.72f
    }

    override fun getItemCount() = filters.size

    /** Swaps the shown catalog, e.g. when a category chip narrows it. */
    fun setFilters(newFilters: List<AdaptiveFilter>) {
        filters = newFilters
        notifyDataSetChanged()
    }
}

/**
 * Adapter per mostrare i filtri attivi (menu destro)
 */
class ActiveFiltersAdapter(
    private val onFilterRemove: (AdaptiveFilter) -> Unit,
    private val onFilterLongClick: (AdaptiveFilter) -> Unit,
    private val onFilterSelect: (AdaptiveFilter) -> Unit = {},
    // docs/03 Piano v7 K3: un tap sull'occhio spegne il filtro *solo* in anteprima
    // (resta configurato, resta candidato all'export salvo l'alert di conferma) —
    // deliberatamente fuori dall'undo stack, come il mute/solo di un livello in
    // qualunque editor: è uno stato di visualizzazione per lavorare più veloce,
    // non una decisione creativa da poter annullare.
    private val onPreviewVisibilityToggle: (AdaptiveFilter) -> Unit = {}
) : RecyclerView.Adapter<ActiveFiltersAdapter.FilterViewHolder>() {

    private var filters: MutableList<AdaptiveFilter> = mutableListOf()

    // docs/03 H3: tap selects (becomes the TARGET-mode filter), long-press expands params.
    private var selectedFilter: AdaptiveFilter? = null

    class FilterViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val previewView: com.programminghut.pose_detection.ui.FilterPreviewView =
            view.findViewById(R.id.filterCardPreview)
        val nameView: TextView = view.findViewById(R.id.filterName)
        val orderNumber: TextView = view.findViewById(R.id.orderNumber)
        val previewVisibilityToggle: ImageView = view.findViewById(R.id.previewVisibilityToggle)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FilterViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_active_filter, parent, false)
        return FilterViewHolder(view)
    }

    override fun onBindViewHolder(holder: FilterViewHolder, position: Int) {
        if (position < 0 || position >= filters.size) return

        val filter = filters[position]

        // Mini-preview dal vivo al posto di un'icona statica (docs/03 I5)
        holder.previewView.filter = filter

        // Più istanze dello stesso tipo si distinguono con un numero progressivo
        // (docs/03 Piano v5 I4, docs/02 4sexies) — calcolato sull'intero stack
        // attivo, non solo su questo layer: due istanze possono stare in layer
        // diversi. Ricalcolato ad ogni bind, mai memorizzato: stabile rispetto
        // all'ordine di attivazione corrente, non a un id che sopravvive alla rimozione.
        val sameType = FilterManager.getActiveFilters().filter { it.id == filter.id }
        holder.nameView.text = if (sameType.size > 1) {
            "${filter.name} #${sameType.indexOf(filter) + 1}"
        } else {
            filter.name
        }

        // Mostra numero ordine (opzionale)
        holder.orderNumber.visibility = View.VISIBLE
        holder.orderNumber.text = (position + 1).toString().padStart(2, '0')

        holder.itemView.isSelected = filter === selectedFilter

        // Tap selects (highlights, becomes the TARGET-mode filter).
        holder.itemView.setOnClickListener {
            onFilterSelect(filter)
        }

        // Long click apre i parametri espansi.
        holder.itemView.setOnLongClickListener {
            onFilterLongClick(filter)
            true
        }

        // Occhio: tap indipendente dal tap sulla card (che seleziona). Alpha, non un
        // drawable diverso, per il feedback visivo — stesso principio già usato sopra
        // per le tile spente in AvailableFiltersAdapter.
        holder.previewVisibilityToggle.alpha = if (filter.isPreviewVisible) 1f else 0.35f
        holder.previewVisibilityToggle.setOnClickListener {
            filter.isPreviewVisible = !filter.isPreviewVisible
            holder.previewVisibilityToggle.alpha = if (filter.isPreviewVisible) 1f else 0.35f
            onPreviewVisibilityToggle(filter)
        }

        // Swipe handling verrà gestito dall'ItemTouchHelper nell'Activity
    }

    override fun getItemCount() = filters.size

    fun updateFilters(newFilters: List<AdaptiveFilter>) {
        filters.clear()
        filters.addAll(newFilters)
        notifyDataSetChanged()
    }

    /** Reflects the activity-wide selection (docs/03 H3) onto this layer's cards, if any is here. */
    fun setSelectedFilter(filter: AdaptiveFilter?) {
        if (selectedFilter === filter) return
        selectedFilter = filter
        notifyDataSetChanged()
    }
    
    fun addFilter(filter: AdaptiveFilter) {
        if (!filters.contains(filter)) {
            filters.add(filter)
            notifyItemInserted(filters.size - 1)
        }
    }
    
    fun removeFilter(position: Int) {
        if (position >= 0 && position < filters.size) {
            val filter = filters[position]
            filters.removeAt(position)
            notifyItemRemoved(position)
            notifyItemRangeChanged(position, filters.size)
            onFilterRemove(filter)
        }
    }
    
    fun moveFilter(fromPosition: Int, toPosition: Int) {
        if (fromPosition < 0 || fromPosition >= filters.size || 
            toPosition < 0 || toPosition >= filters.size) return
            
        val filter = filters.removeAt(fromPosition)
        filters.add(toPosition, filter)
        notifyItemMoved(fromPosition, toPosition)
    }
}
