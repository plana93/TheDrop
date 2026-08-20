package com.programminghut.pose_detection.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.programminghut.pose_detection.R
import com.programminghut.pose_detection.effects.Layer

/**
 * Overview deck (docs/03 Piano v5 J6, docs/02 4bis): all layers as a compact vertical
 * list — "quale layer è attivo → cosa contiene → dove si trova nello stack" at a
 * glance, the three things the founder said navigation must make obvious. Tap selects
 * (closes back to the editing pager on that layer); drag reorders and swipe
 * deletes/duplicates, both wired by the caller via `ItemTouchHelper` — this adapter
 * only renders and reports which layer a gesture landed on.
 */
class LayerOverviewAdapter(
    private val onSelect: (Layer) -> Unit,
    private val onRename: (Layer) -> Unit
) : RecyclerView.Adapter<LayerOverviewAdapter.LayerViewHolder>() {

    private val layers = mutableListOf<Layer>()
    private var selectedLayerId: String? = null

    class LayerViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val orderNumber: TextView = view.findViewById(R.id.overviewOrderNumber)
        val name: TextView = view.findViewById(R.id.overviewLayerName)
        val summary: TextView = view.findViewById(R.id.overviewLayerSummary)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LayerViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_layer_overview_card, parent, false)
        return LayerViewHolder(view)
    }

    override fun onBindViewHolder(holder: LayerViewHolder, position: Int) {
        val layer = layers[position]
        holder.orderNumber.text = (position + 1).toString().padStart(2, '0')
        holder.name.text = layer.name
        holder.summary.text = if (layer.filters.isEmpty()) {
            "EMPTY"
        } else {
            val names = layer.filters.joinToString(", ") { it.name }
            if (names.length > 42) names.take(39) + "…" else names
        }
        holder.itemView.isSelected = layer.id == selectedLayerId
        holder.itemView.setOnClickListener { onSelect(layer) }
        holder.itemView.setOnLongClickListener { onRename(layer); true }
    }

    override fun getItemCount() = layers.size

    fun submitLayers(newLayers: List<Layer>, currentSelectedId: String?) {
        layers.clear()
        layers.addAll(newLayers)
        selectedLayerId = currentSelectedId
        notifyDataSetChanged()
    }

    fun layerAt(position: Int): Layer? = layers.getOrNull(position)
}
