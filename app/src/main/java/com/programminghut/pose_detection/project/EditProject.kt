package com.programminghut.pose_detection.project

import com.programminghut.pose_detection.effects.AdaptiveFilter
import com.programminghut.pose_detection.effects.Layer
import com.programminghut.pose_detection.effects.RecordedMotion
import com.programminghut.pose_detection.timeline.DropCurve
import com.programminghut.pose_detection.timeline.DropPreset

/**
 * Immutable snapshot of an edit, per docs/03_STATO_TECNICO_E_ROADMAP.md ("Modello
 * minimo"), G3 ("Layer") e Piano v5 I4. [DropCurve] already is this project's
 * modulation envelope — it is reused directly instead of introducing a second,
 * parallel envelope type, both for the master curve and for each filter's own
 * curve ([FilterInstance.curve]; layers hold no curve of their own, I3).
 *
 * Source of truth per `saveFilterSettings()`/`loadFilterSettings()`
 * (`UrbanCameraActivityRefactored`, I4) — non più un tipo isolato in attesa di un
 * chiamante: le preferenze piatte per-tipo non reggevano istanze multiple dello
 * stesso filtro, questo modello sì (`FilterInstance.instanceId` distingue le
 * istanze, `filterType` è il tipo condiviso).
 */
data class EditProject(
    val id: String,
    val source: SourceMedia,
    val layers: List<LayerInstance>,
    val energyEnvelope: DropCurve,
    val audioPolicy: AudioPolicy,
    val export: ExportSettings,
    val seed: Long,
    val durationMs: Long,
) {
    companion object {
        /** Snapshots the live, mutable [FilterManager] layer stack into an immutable list. */
        fun captureLayers(layers: List<Layer>): List<LayerInstance> =
            layers.mapIndexed { index, layer ->
                LayerInstance(
                    layerId = layer.id,
                    name = layer.name,
                    order = index,
                    filters = layer.filters.mapIndexed { filterIndex, filter ->
                        FilterInstance(
                            instanceId = filter.instanceId,
                            filterType = filter.id,
                            order = filterIndex,
                            parameters = filter.parameters.mapValues { (_, parameter) -> parameter.serialize() },
                            curve = filter.curve,
                            recordedMotion = filter.recordedMotion,
                            // A filter present in a layer's list *is*, by this codebase's
                            // invariant, active — `filter.isActive` isn't a reliable second
                            // source of truth (e.g. a filter built outside FilterManager
                            // never has it set). `enabled` exists for a future "mute without
                            // removing" feature, not represented here yet.
                            enabled = true,
                            // Real value this time (docs/03 Piano v7 K3) — the preview
                            // visibility toggle is exactly the "mute without removing" the
                            // comment above anticipated, just for a different field.
                            previewVisible = filter.isPreviewVisible
                        )
                    }
                )
            }

        /**
         * Rebuilds a captured layer list as fresh [Layer] instances. Each [FilterInstance]
         * is restored by *cloning* the matching catalog prototype from [availablePool] (by
         * [FilterInstance.filterType]) — never by mutating the shared prototype directly,
         * which would make two instances of the same type collapse into one object. Unknown
         * filter types, unknown parameter keys, or `enabled = false` entries are skipped
         * rather than failing, so a project saved before a filter's parameter set changed —
         * or a JSON hand-written by an external LLM (docs/02 §6) — still restores what
         * still applies instead of refusing to load. A companion function, not an instance
         * method: restoring only ever needs the layer list, never the rest of a full
         * [EditProject] (source media, export settings, ...) — the persistence boundary
         * (`saveFilterSettings`/`loadFilterSettings`, I4) only round-trips the filter stack
         * today, not a complete project.
         */
        fun restoreLayers(layers: List<LayerInstance>, availablePool: List<AdaptiveFilter>): List<Layer> =
            layers.sortedBy { it.order }.map { layerInstance ->
                val restoredFilters = layerInstance.filters
                    .sortedBy { it.order }
                    .filter { it.enabled }
                    .mapNotNull { instance ->
                        availablePool.find { it.id == instance.filterType }?.clone()?.also { filter ->
                            filter.instanceId = instance.instanceId
                            filter.isActive = true
                            instance.parameters.forEach { (key, serialized) ->
                                filter.parameters[key]?.deserialize(serialized)
                            }
                            filter.curve = instance.curve
                            filter.recordedMotion = instance.recordedMotion
                            filter.isPreviewVisible = instance.previewVisible
                        }
                    }
                Layer(
                    id = layerInstance.layerId,
                    name = layerInstance.name,
                    filters = restoredFilters.toMutableList()
                )
            }
    }

    /** @see Companion.restoreLayers */
    fun restoreLayers(availablePool: List<AdaptiveFilter>): List<Layer> =
        Companion.restoreLayers(layers, availablePool)
}

data class SourceMedia(
    val uri: String,
    val isImage: Boolean,
    val displayName: String,
)

/** A layer's identity and its ordered filter stack — a pure container, no curve of its own. */
data class LayerInstance(
    val layerId: String,
    val name: String,
    val order: Int,
    val filters: List<FilterInstance>,
)

/**
 * One active filter *instance*. [filterType] is the catalog id, shared by every
 * instance of that type; [instanceId] is unique per instance (docs/03 Piano v5 I4)
 * — the two used to be conflated when only one instance per type could ever exist.
 */
data class FilterInstance(
    val instanceId: String,
    val filterType: String,
    val order: Int,
    val parameters: Map<String, String>,
    val curve: DropCurve = DropCurve.preset(DropPreset.FLAT),
    val enabled: Boolean = true,
    // docs/03 Piano v7 K3: visibilità nell'anteprima live, indipendente da [enabled]
    // (presenza nello stack). Default true così un progetto salvato prima di K3
    // restora tutto visibile, comportamento identico a prima di questo campo.
    val previewVisible: Boolean = true,
    // Not persisted before docs/03 Piano v5 I6 — every undo/redo (and, incidentally,
    // every app restart, since saveFilterSettings()/loadFilterSettings() share this
    // model) would otherwise silently drop a recorded performance.
    val recordedMotion: RecordedMotion? = null,
)

enum class AudioPolicy { KEEP, MUTE }

data class ExportSettings(
    val targetFps: Int,
)
