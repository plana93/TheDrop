package com.programminghut.pose_detection.project

import com.programminghut.pose_detection.effects.FilterParameter
import com.programminghut.pose_detection.effects.SignalTargetFilter
import com.programminghut.pose_detection.effects.GlyphFieldFilter
import com.programminghut.pose_detection.effects.Layer
import com.programminghut.pose_detection.effects.MotionSample
import com.programminghut.pose_detection.effects.RecordedMotion
import com.programminghut.pose_detection.timeline.DropCurve
import com.programminghut.pose_detection.timeline.DropPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditProjectTest {

    private fun sampleProject(layers: List<Layer>) =
        EditProject(
            id = "test-project",
            source = SourceMedia(uri = "content://fixture", isImage = true, displayName = "FIXTURE.JPG"),
            layers = EditProject.captureLayers(layers),
            energyEnvelope = DropCurve.preset(DropPreset.BUILD),
            audioPolicy = AudioPolicy.MUTE,
            export = ExportSettings(targetFps = 30),
            seed = 42L,
            durationMs = 8_000L,
        )

    @Test
    fun captureLayers_preservesOrderFilterCurveAndParameterValues() {
        val target = SignalTargetFilter().also {
            it.updateParameter("centerX", 0.75f)
            it.updateParameter("rings", 6f)
            it.curve = DropCurve.preset(DropPreset.PULSE)
        }
        val layer = Layer(id = "layer_a", name = "LAYER 01", filters = mutableListOf(target))
        val project = sampleProject(listOf(layer))

        assertEquals(1, project.layers.size)
        assertEquals("layer_a", project.layers[0].layerId)
        assertEquals("LAYER 01", project.layers[0].name)
        assertEquals(1, project.layers[0].filters.size)
        assertEquals("signal_target", project.layers[0].filters[0].filterType)
        assertEquals(DropCurve.preset(DropPreset.PULSE).points, project.layers[0].filters[0].curve.points)
        assertEquals("0.75", project.layers[0].filters[0].parameters.getValue("centerX"))
        assertEquals("6.0", project.layers[0].filters[0].parameters.getValue("rings"))
    }

    @Test
    fun restoreLayers_appliesSavedParametersAndCurveOntoMatchingPoolFilters() {
        val savedTarget = SignalTargetFilter().also {
            it.updateParameter("centerX", 0.9f)
            it.curve = DropCurve.preset(DropPreset.DROP_01)
        }
        val layer = Layer(id = "layer_a", name = "LAYER 01", filters = mutableListOf(savedTarget))
        val project = sampleProject(listOf(layer))

        // A fresh pool, as if the app had just been relaunched with default parameter values.
        val freshPool = listOf(SignalTargetFilter(), GlyphFieldFilter())

        val restored = project.restoreLayers(freshPool)

        assertEquals(1, restored.size)
        assertEquals("layer_a", restored[0].id)
        assertEquals(1, restored[0].filters.size)
        assertEquals("signal_target", restored[0].filters[0].id)
        assertEquals(DropCurve.preset(DropPreset.DROP_01).points, restored[0].filters[0].curve.points)
        val restoredCenterX = (restored[0].filters[0].parameters.getValue("centerX") as FilterParameter.Slider).value
        assertEquals(0.9f, restoredCenterX, 0.0001f)
    }

    @Test
    fun restoreLayers_skipsUnknownFilterIdWithoutCrashing() {
        val layer = Layer(id = "layer_a", name = "LAYER 01", filters = mutableListOf(SignalTargetFilter()))
        val project = sampleProject(listOf(layer))

        // Pool no longer contains signal_target (e.g. removed in a later app version).
        val restored = project.restoreLayers(listOf(GlyphFieldFilter()))

        assertEquals(1, restored.size)
        assertTrue(restored[0].filters.isEmpty())
    }

    @Test
    fun restoreLayers_skipsUnknownParameterKeyWithoutCrashing() {
        val instance = FilterInstance(
            instanceId = "signal_target#1",
            filterType = "signal_target",
            order = 0,
            parameters = mapOf("centerX" to "0.4", "no_longer_exists" to "1")
        )
        val project = EditProject(
            id = "test-project",
            source = SourceMedia("content://fixture", true, "FIXTURE.JPG"),
            layers = listOf(
                LayerInstance(layerId = "layer_a", name = "LAYER 01", order = 0, filters = listOf(instance))
            ),
            energyEnvelope = DropCurve.preset(DropPreset.FLAT),
            audioPolicy = AudioPolicy.KEEP,
            export = ExportSettings(30),
            seed = 1L,
            durationMs = 5_000L,
        )

        val restored = project.restoreLayers(listOf(SignalTargetFilter()))

        assertEquals(1, restored[0].filters.size)
        val restoredCenterX = (restored[0].filters[0].parameters.getValue("centerX") as FilterParameter.Slider).value
        assertEquals(0.4f, restoredCenterX, 0.0001f)
    }

    @Test
    fun restoreLayers_twoInstancesOfTheSameTypeRestoreAsIndependentObjects() {
        // docs/03 Piano v5 I4: two FilterInstance entries sharing a filterType must
        // restore as two distinct clones, not the same mutated pool object twice.
        val first = FilterInstance(
            instanceId = "kaleidoscope#1",
            filterType = "kaleidoscope",
            order = 0,
            parameters = mapOf("segments" to "6.0"),
            curve = DropCurve.preset(DropPreset.PULSE)
        )
        val second = FilterInstance(
            instanceId = "kaleidoscope#2",
            filterType = "kaleidoscope",
            order = 1,
            parameters = mapOf("segments" to "12.0"),
            curve = DropCurve.preset(DropPreset.BUILD)
        )
        val layerInstance = LayerInstance(layerId = "layer_a", name = "LAYER 01", order = 0, filters = listOf(first, second))

        val restored = EditProject.restoreLayers(listOf(layerInstance), listOf(com.programminghut.pose_detection.effects.KaleidoscopeFilter()))

        assertEquals(2, restored[0].filters.size)
        val a = restored[0].filters[0]
        val b = restored[0].filters[1]
        assertTrue("Two instances must be different objects", a !== b)
        assertEquals("kaleidoscope#1", a.instanceId)
        assertEquals("kaleidoscope#2", b.instanceId)
        assertEquals(6f, (a.parameters.getValue("segments") as FilterParameter.Slider).value, 0.0001f)
        assertEquals(12f, (b.parameters.getValue("segments") as FilterParameter.Slider).value, 0.0001f)
        assertEquals(DropCurve.preset(DropPreset.PULSE).points, a.curve.points)
        assertEquals(DropCurve.preset(DropPreset.BUILD).points, b.curve.points)
    }

    @Test
    fun captureThenRestore_isIdempotent() {
        val original = Layer(
            id = "layer_a",
            name = "LAYER 01",
            filters = mutableListOf(
                SignalTargetFilter().also {
                    it.updateParameter("size", 200f)
                    it.curve = DropCurve.preset(DropPreset.PULSE)
                }
            )
        )
        val project = sampleProject(listOf(original))

        val restored = project.restoreLayers(listOf(SignalTargetFilter()))
        val recaptured = EditProject.captureLayers(restored)

        assertEquals(project.layers, recaptured)
    }

    @Test
    fun captureLayers_andRestoreLayers_preserveRecordedMotion() {
        // docs/03 Piano v5 I6: recordedMotion was missing from FilterInstance until undo/
        // redo needed it — every restore would otherwise silently drop a performance.
        val motion = RecordedMotion(listOf(MotionSample(0L, 0.2f, 0.3f), MotionSample(500L, 0.8f, 0.1f)))
        val original = Layer(
            id = "layer_a",
            name = "LAYER 01",
            filters = mutableListOf(SignalTargetFilter().also { it.recordedMotion = motion })
        )
        val project = sampleProject(listOf(original))

        assertEquals(motion, project.layers[0].filters[0].recordedMotion)

        val restored = project.restoreLayers(listOf(SignalTargetFilter()))

        assertEquals(motion, restored[0].filters[0].recordedMotion)
    }

    @Test
    fun captureLayers_andRestoreLayers_preservePreviewVisibility() {
        // docs/03 Piano v7 K3: a filter toggled off in the live preview must reopen
        // still off — the toggle is a real per-instance state, not a transient one
        // that quietly resets to "visible" on every save/reload.
        val hidden = SignalTargetFilter().also { it.isPreviewVisible = false }
        val layer = Layer(id = "layer_a", name = "LAYER 01", filters = mutableListOf(hidden))
        val project = sampleProject(listOf(layer))

        assertEquals(false, project.layers[0].filters[0].previewVisible)

        val restored = project.restoreLayers(listOf(SignalTargetFilter()))

        assertEquals(false, restored[0].filters[0].isPreviewVisible)
    }

    @Test
    fun captureLayers_defaultsPreviewVisibleToTrue() {
        val visible = SignalTargetFilter() // isPreviewVisible left at its default
        val layer = Layer(id = "layer_a", name = "LAYER 01", filters = mutableListOf(visible))
        val project = sampleProject(listOf(layer))

        assertEquals(true, project.layers[0].filters[0].previewVisible)
    }
}
