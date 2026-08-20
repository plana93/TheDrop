package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import com.programminghut.pose_detection.effects.SkeletonFilter
import com.programminghut.pose_detection.effects.GlowDotsFilter
import com.programminghut.pose_detection.effects.UrbanBoxesFilter
import com.programminghut.pose_detection.effects.ColorAdjustmentFilter
import com.programminghut.pose_detection.effects.BlurFilter
import com.programminghut.pose_detection.timeline.DropCurve

/**
 * Gestisce tutti i filtri adattivi disponibili e quelli attualmente attivi
 * Singleton pattern per accesso globale
 *
 * Active filters live inside [Layer]s (docs/03 G3). `getActiveFilters()` and
 * `moveActiveFilter()` still see one flat, ordered list — every pre-layer call
 * site keeps working unchanged, because with exactly one default layer the
 * flat view and the layered view are the same list.
 */
object FilterManager {

    // Lista di tutti i filtri disponibili
    private val availableFilters = mutableListOf<AdaptiveFilter>()

    // Layer ordinati; le loro liste filtri concatenate sono lo stack attivo.
    private val layers = mutableListOf<Layer>()

    // Listener per cambiamenti nella lista filtri
    private val listeners = mutableListOf<FilterChangeListener>()

    // Suffisso univoco per instanceId (docs/03 Piano v5 I4) — mai riusato nel processo.
    private var nextInstanceSeq = 0

    /**
     * Inizializza il manager con tutti i filtri disponibili
     */
    fun initialize(filters: List<AdaptiveFilter>) {
        layers.forEach { layer -> layer.filters.forEach { it.isActive = false } }
        layers.clear()
        availableFilters.clear()
        availableFilters.addAll(filters)
    }

    /**
     * Registra tutti i filtri built-in
     */
    fun registerDefaultFilters() {
        val defaultFilters = listOf(
            SkeletonFilter(),
            GlowDotsFilter(),
            ConnectedLineCenterSobel(),
            UrbanBoxesFilter(),
            ColorAdjustmentFilter(),
            GlyphFieldFilter(),
            SignalTargetFilter(),
            BlurFilter(),
            ChromaticAberrationFilter(),
            KaleidoscopeFilter(),
            PixelSortFilter(),
            // docs/03 Piano v7 K5 (punto 6): base di visual processing classico.
            BlackWhiteFilter(),
            DuotoneFilter(),
            PosterizeFilter(),
            ColorBalanceFilter(),
            WaveDistortionFilter(),
            PixelateFilter(),
            NoiseFilter(),
            GlitchFilter(),
            ScanlineFilter(),
            // docs/03 Piano v7 K6 (punto 7): testo come oggetto animabile.
            TextOverlayFilter()
        )
        initialize(defaultFilters)
    }

    /**
     * Restituisce tutti i filtri disponibili
     */
    fun getAvailableFilters(): List<AdaptiveFilter> {
        return availableFilters.toList()
    }

    /**
     * Restituisce i filtri attualmente attivi, in ordine di layer poi di stack interno.
     */
    fun getActiveFilters(): List<AdaptiveFilter> {
        return layers.flatMap { it.filters }
    }

    // ===== Layer management =====

    /**
     * The layer new activations land in: the most recently added one, so
     * "add a layer, then tap filters in the library" fills that new layer —
     * the flow docs/02 4bis describes — without a separate "select target
     * layer" control yet.
     */
    private fun defaultLayer(): Layer {
        if (layers.isEmpty()) {
            layers.add(Layer(id = "layer_${System.currentTimeMillis()}", name = "LAYER 01"))
            notifyLayersChanged()
        }
        return layers.last()
    }

    fun getLayers(): List<Layer> = layers.toList()

    fun addLayer(name: String? = null): Layer {
        val layer = Layer(
            id = "layer_${System.currentTimeMillis()}_${layers.size}",
            name = name ?: "LAYER ${(layers.size + 1).toString().padStart(2, '0')}"
        )
        layers.add(layer)
        notifyLayersChanged()
        return layer
    }

    /** Filters inside the removed layer are deactivated, not moved: no layer to guess as their new home. */
    fun removeLayer(layerId: String) {
        val layer = layers.find { it.id == layerId } ?: return
        layer.filters.forEach { it.isActive = false }
        layers.remove(layer)
        notifyLayersChanged()
    }

    fun moveLayer(fromPosition: Int, toPosition: Int) {
        if (fromPosition !in layers.indices || toPosition !in layers.indices) return
        val layer = layers.removeAt(fromPosition)
        layers.add(toPosition, layer)
        notifyLayersChanged()
    }

    fun renameLayer(layerId: String, name: String) {
        layers.find { it.id == layerId }?.let {
            it.name = name
            notifyLayersChanged()
        }
    }

    /**
     * Clones a layer and every filter instance inside it (docs/03 Piano v5 J6 — deferred
     * since H2, needed for the overview deck's "Duplicate" action). Each cloned filter
     * gets a fresh `instanceId`, same as [activateFilter] — two layers must never share
     * a live instance object. The duplicate is inserted right after the source layer,
     * not appended to the end, so it reads as "a copy of this one" in the stack order.
     */
    fun duplicateLayer(layerId: String): Layer? {
        val sourceIndex = layers.indexOfFirst { it.id == layerId }
        if (sourceIndex < 0) return null
        val source = layers[sourceIndex]
        val clonedFilters = source.filters.map { filter ->
            filter.clone().also { it.instanceId = "${filter.id}#${++nextInstanceSeq}" }
        }
        val duplicate = Layer(
            id = "layer_${System.currentTimeMillis()}_${layers.size}",
            name = "${source.name} COPY",
            filters = clonedFilters.toMutableList()
        )
        layers.add(sourceIndex + 1, duplicate)
        notifyLayersChanged()
        return duplicate
    }

    fun moveFilterToLayer(filter: AdaptiveFilter, targetLayerId: String) {
        val target = layers.find { it.id == targetLayerId } ?: return
        val source = layers.find { it.filters.contains(filter) }
        if (source === target) return
        source?.filters?.remove(filter)
        target.filters.add(filter)
        notifyFiltersReordered()
    }

    /**
     * Attiva un *tipo* di filtro: clona sempre il prototipo di catalogo invece di
     * riusarlo (docs/03 Piano v5 I4) — così lo stesso tipo può avere più istanze
     * indipendenti attive insieme, ognuna con parametri/curva propri. `prototype`
     * (di solito una entry di [getAvailableFilters]) non viene mai mutato né
     * aggiunto direttamente a un layer; l'istanza restituita è quella viva.
     *
     * `targetLayerId` (docs/03 Piano v5 J1): il layer che l'utente sta *guardando*,
     * non necessariamente l'ultimo creato. Prima di J1 ogni attivazione finiva
     * sempre nell'ultimo layer indipendentemente da quale fosse in vista — "aggiungi
     * un filtro al Layer 3" spesso finiva altrove. `null` (usato da chi non ha un
     * layer specifico in mente, es. il ripristino dello stack di default) ricade sul
     * comportamento precedente, l'ultimo layer.
     */
    fun activateFilter(prototype: AdaptiveFilter, targetLayerId: String? = null): AdaptiveFilter {
        val instance = prototype.clone()
        instance.instanceId = "${prototype.id}#${++nextInstanceSeq}"
        instance.isActive = true
        val target = targetLayerId?.let { id -> layers.find { it.id == id } } ?: defaultLayer()
        target.filters.add(instance)
        notifyFilterActivated(instance)
        return instance
    }

    /**
     * Disattiva un'istanza attiva (la rimuove dal suo layer). Serve l'oggetto
     * istanza esatto — l'id di tipo da solo non basta più a identificarla
     * univocamente con più istanze dello stesso tipo attive.
     */
    fun deactivateFilter(filter: AdaptiveFilter) {
        if (layers.none { it.filters.remove(filter) }) return
        filter.isActive = false
        notifyFilterDeactivated(filter)
    }

    /** Quante istanze del tipo [typeId] sono attive ora — per il badge contatore in libreria (docs/03 I4). */
    fun activeInstanceCountFor(typeId: String): Int = getActiveFilters().count { it.id == typeId }

    /**
     * Cambia l'ordine di un filtro nello stack attivo (vista piatta su tutti i layer).
     */
    fun moveActiveFilter(fromPosition: Int, toPosition: Int) {
        val flat = getActiveFilters()
        if (fromPosition !in flat.indices || toPosition !in flat.indices) return
        val filter = flat[fromPosition]
        val sourceLayer = layers.find { it.filters.contains(filter) } ?: return
        sourceLayer.filters.remove(filter)

        var remaining = toPosition.coerceIn(0, flat.size - 1)
        var targetLayer = layers.last()
        for (layer in layers) {
            val size = layer.filters.size
            if (remaining <= size) {
                targetLayer = layer
                break
            }
            remaining -= size
        }
        targetLayer.filters.add(remaining.coerceIn(0, targetLayer.filters.size), filter)
        notifyFiltersReordered()
    }

    /**
     * Applica tutti i layer in ordine (contenitori puri, docs/03 Piano v5 I3 — nessuna
     * curva propria). L'energia effettiva di un filtro è energia master (già impostata
     * su FrameClock da chi chiama) moltiplicata per la curva propria del filtro,
     * valutata sulla stessa posizione normalizzata. Un filtro sotto soglia FILTERS OFF
     * non disegna, esattamente come oggi succede per il master.
     */
    /**
     * `poseProvider` is called once per active pose-requiring filter, with *that*
     * filter's own ROI rect (`null` = full frame) — docs/03 Piano v7 K3: the model
     * runs *inside* each filter's own zone, not once on the full frame with the
     * result clipped afterward. Two Animated Skeleton instances with LEFT/RIGHT
     * zones therefore each find their own person, independently. The caller (the
     * Activity) owns the actual TFLite call and its thread-safety lock — this
     * function only decides *when* and *with what rect* to ask for a detection.
     * Known cost: two instances sharing the same zone still trigger two separate
     * detections — no cross-instance memoization yet, not needed until it's a
     * measured problem.
     *
     * `includeHiddenInPreview` (K3, mitigazione performance): un filtro con
     * `isPreviewVisible = false` salta disegno *e* la propria (potenzialmente
     * costosa) chiamata a `poseProvider` di default — passare `true` (l'export
     * dopo conferma dell'alert) lo forza a essere incluso comunque.
     */
    fun applyFilters(
        canvas: Canvas,
        bitmap: Bitmap,
        includeHiddenInPreview: Boolean = false,
        poseProvider: (roi: RectF?) -> FloatArray?
    ) {
        val masterEnergy = FrameClock.energy
        val normalizedTime = FrameClock.normalizedTime
        layers.forEach { layer ->
            layer.filters.forEach filterLoop@{ filter ->
                if (!filter.isActive) return@filterLoop
                if (!filter.isPreviewVisible && !includeHiddenInPreview) return@filterLoop
                val filterEnergy = masterEnergy * filter.curve.energyAt(normalizedTime)
                if (filterEnergy <= DropCurve.FILTERS_OFF_THRESHOLD) return@filterLoop
                FrameClock.withEnergyOverride(filterEnergy) {
                    // Recorded motion (docs/03 H4) drives position before this frame's
                    // draw, evaluated on the same presentation timestamp as everything
                    // else — so a filter with no recording keeps its static position
                    // unchanged, matching today's behavior exactly.
                    val motion = filter.recordedMotion
                    if (motion != null && filter is PositionableFilter) {
                        motion.positionAt(FrameClock.projectTimeMs)?.let { (x, y) ->
                            filter.setNormalizedPosition(x, y)
                        }
                    }
                    val keypoints = if (filter.requiresPose) {
                        poseProvider(filter.roiClipRect(bitmap.width, bitmap.height))
                    } else null
                    filter.apply(canvas, bitmap, keypoints)
                }
            }
        }
    }

    /**
     * Trova un filtro per ID
     */
    fun findFilterById(id: String): AdaptiveFilter? {
        return availableFilters.find { it.id == id }
    }

    /**
     * Resetta tutti i filtri ai parametri di default
     */
    fun resetAllFilters() {
        availableFilters.forEach { it.resetParameters() }
    }

    /**
     * Disattiva tutti i filtri
     */
    fun deactivateAll() {
        layers.forEach { layer -> layer.filters.forEach { it.isActive = false } }
        layers.forEach { it.filters.clear() }
        availableFilters.forEach { it.isActive = false }
        notifyAllFiltersDeactivated()
    }

    /**
     * Sostituisce in blocco lo stack di layer con istanze già pronte (docs/03 Piano
     * v5 I4) — usato al ripristino di un `EditProject` persistito
     * (`EditProject.restoreLayers()` le ha già clonate dal pool e ha già
     * assegnato parametri/curva/instanceId). A differenza di [activateFilter],
     * qui le istanze non vengono clonate di nuovo: sono già quelle da usare.
     */
    fun restoreLayers(newLayers: List<Layer>) {
        layers.forEach { layer -> layer.filters.forEach { it.isActive = false } }
        layers.clear()
        newLayers.forEach { layer -> layer.filters.forEach { it.isActive = true } }
        layers.addAll(newLayers)
        // Restored instanceIds carry an old numeric suffix from a previous process —
        // bump the sequence past it so a freshly activated filter can never coin an
        // instanceId that collides with one just restored.
        val restoredMaxSeq = newLayers.flatMap { it.filters }
            .mapNotNull { it.instanceId.substringAfterLast('#', "").toIntOrNull() }
            .maxOrNull() ?: 0
        if (restoredMaxSeq > nextInstanceSeq) nextInstanceSeq = restoredMaxSeq
        notifyLayersChanged()
    }

    // ===== Listener Management =====

    fun addListener(listener: FilterChangeListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: FilterChangeListener) {
        listeners.remove(listener)
    }

    private fun notifyFilterActivated(filter: AdaptiveFilter) {
        listeners.forEach { it.onFilterActivated(filter) }
    }

    private fun notifyFilterDeactivated(filter: AdaptiveFilter) {
        listeners.forEach { it.onFilterDeactivated(filter) }
    }

    private fun notifyFiltersReordered() {
        listeners.forEach { it.onFiltersReordered(getActiveFilters()) }
    }

    private fun notifyAllFiltersDeactivated() {
        listeners.forEach { it.onAllFiltersDeactivated() }
    }

    private fun notifyLayersChanged() {
        listeners.forEach { it.onLayersChanged(layers.toList()) }
    }

    /**
     * Interface per ascoltare i cambiamenti nei filtri
     */
    interface FilterChangeListener {
        fun onFilterActivated(filter: AdaptiveFilter) {}
        fun onFilterDeactivated(filter: AdaptiveFilter) {}
        fun onFiltersReordered(filters: List<AdaptiveFilter>) {}
        fun onAllFiltersDeactivated() {}
        fun onLayersChanged(layers: List<Layer>) {}
    }
}
