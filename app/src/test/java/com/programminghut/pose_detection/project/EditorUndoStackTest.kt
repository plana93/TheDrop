package com.programminghut.pose_detection.project

import com.programminghut.pose_detection.timeline.DropCurve
import com.programminghut.pose_detection.timeline.DropPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorUndoStackTest {

    private fun snapshot(curve: DropPreset) = EditorSnapshot(layers = emptyList(), masterCurve = DropCurve.preset(curve))

    @Test
    fun `fresh stack cannot undo or redo`() {
        val stack = EditorUndoStack()

        assertFalse(stack.canUndo)
        assertFalse(stack.canRedo)
        assertNull(stack.undo(snapshot(DropPreset.FLAT)))
        assertNull(stack.redo(snapshot(DropPreset.FLAT)))
    }

    @Test
    fun `recordBeforeChange then undo restores the recorded state`() {
        val stack = EditorUndoStack()
        val before = snapshot(DropPreset.FLAT)
        stack.recordBeforeChange(before)

        val restored = stack.undo(snapshot(DropPreset.BUILD))

        assertEquals(before, restored)
        assertFalse(stack.canUndo)
    }

    @Test
    fun `undo then redo returns to the state before undo`() {
        val stack = EditorUndoStack()
        val before = snapshot(DropPreset.FLAT)
        val after = snapshot(DropPreset.BUILD)
        stack.recordBeforeChange(before)

        val undone = stack.undo(after)
        val redone = stack.redo(undone!!)

        assertEquals(after, redone)
        assertFalse(stack.canRedo)
        assertTrue(stack.canUndo) // undo() pushed `after` back onto the undo stack via redo()
    }

    @Test
    fun `a new recorded change clears redo history`() {
        val stack = EditorUndoStack()
        stack.recordBeforeChange(snapshot(DropPreset.FLAT))
        stack.undo(snapshot(DropPreset.BUILD))
        assertTrue(stack.canRedo)

        stack.recordBeforeChange(snapshot(DropPreset.PULSE))

        assertFalse("A new action should invalidate whatever redo history existed", stack.canRedo)
    }

    @Test
    fun `undo stack depth is capped, oldest entries drop first`() {
        val stack = EditorUndoStack(maxDepth = 2)
        stack.recordBeforeChange(snapshot(DropPreset.FLAT))   // will be dropped
        stack.recordBeforeChange(snapshot(DropPreset.BUILD))
        stack.recordBeforeChange(snapshot(DropPreset.PULSE))

        val first = stack.undo(snapshot(DropPreset.DROP_01))
        val second = stack.undo(first!!)

        assertEquals(DropPreset.PULSE, presetOf(first))
        assertEquals(DropPreset.BUILD, presetOf(second!!))
        assertFalse("FLAT should have been evicted once depth exceeded 2", stack.canUndo)
    }

    private fun presetOf(snapshot: EditorSnapshot): DropPreset? =
        DropPreset.entries.find { DropCurve.preset(it).points == snapshot.masterCurve.points }
}
