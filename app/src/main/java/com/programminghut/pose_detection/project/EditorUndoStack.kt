package com.programminghut.pose_detection.project

import com.programminghut.pose_detection.timeline.DropCurve

/**
 * One point-in-time snapshot of everything undo/redo protects (docs/01, "Sessione e
 * attenzione": undo/redo is an explicit MVP requirement, not deferrable debt).
 * [layers] already captures per-instance parameters, curve and recorded motion via
 * [EditProject.captureLayers] — the master curve lives outside [com.programminghut.pose_detection.effects.FilterManager]
 * (in the Activity), so it is snapshotted alongside explicitly.
 */
data class EditorSnapshot(
    val layers: List<LayerInstance>,
    val masterCurve: DropCurve
)

/**
 * Undo/redo over [EditorSnapshot] (docs/03 Piano v5 I6). Cheap because [LayerInstance]/
 * [DropCurve] are already immutable — recording a checkpoint copies references, not
 * mutable state, the exact reason I6 was sequenced after I4 made [EditProject] the real
 * source of truth instead of building this over scattered mutable state.
 *
 * Scope (deliberate, documented here so it isn't mistaken for an oversight): a checkpoint
 * is recorded before *discrete* actions (activate/deactivate a filter, add/remove/rename/
 * reorder a layer, reset parameters, add/delete a curve point, commit a recording, ...),
 * never on every intermediate tick of a continuous drag (slider, curve point drag, canvas
 * target drag) — that would flood the stack with near-duplicate snapshots and make "undo"
 * only step back a few milliseconds of a gesture instead of the gesture itself. Undo for
 * continuous edits is future work (docs/03), not part of this pass.
 */
class EditorUndoStack(private val maxDepth: Int = 50) {
    private val undoStack = ArrayDeque<EditorSnapshot>()
    private val redoStack = ArrayDeque<EditorSnapshot>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** Call BEFORE applying a mutation, with the state as it is right now (about to become the past). */
    fun recordBeforeChange(current: EditorSnapshot) {
        undoStack.addLast(current)
        if (undoStack.size > maxDepth) undoStack.removeFirst()
        redoStack.clear() // a new action invalidates redo: it only replays what undo just undid.
    }

    /** Returns the snapshot to restore, pushing [current] onto redo — or null if nothing to undo. */
    fun undo(current: EditorSnapshot): EditorSnapshot? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        return previous
    }

    /** Returns the snapshot to restore, pushing [current] onto undo — or null if nothing to redo. */
    fun redo(current: EditorSnapshot): EditorSnapshot? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
