package com.programminghut.pose_detection.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * FilterManager is a singleton object, so each test resets it via initialize()
 * for a clean slate — Kotlin object state otherwise leaks between test methods.
 */
class FilterManagerTest {

    @Before
    fun resetManager() {
        FilterManager.initialize(listOf(SignalTargetFilter(), GlyphFieldFilter(), BlurFilter()))
    }

    private fun pool() = FilterManager.getAvailableFilters()

    @Test
    fun `activating the first filter creates a default layer`() {
        assertTrue(FilterManager.getLayers().isEmpty())

        val instance = FilterManager.activateFilter(pool()[0])

        assertEquals(1, FilterManager.getLayers().size)
        assertEquals(listOf(instance), FilterManager.getActiveFilters())
    }

    @Test
    fun `activateFilter never returns the catalog prototype itself`() {
        val prototype = pool()[0]
        val instance = FilterManager.activateFilter(prototype)

        assertTrue("Activation must clone, not reuse, the prototype", instance !== prototype)
        assertFalse("The catalog prototype itself is never marked active", prototype.isActive)
        assertTrue(instance.isActive)
    }

    @Test
    fun `activating the same type twice creates two independent instances`() {
        // docs/03 Piano v5 I4: repeated filters are the whole point of cloning on activation.
        val prototype = pool()[0]
        val first = FilterManager.activateFilter(prototype)
        val second = FilterManager.activateFilter(prototype)

        assertEquals(2, FilterManager.getActiveFilters().size)
        assertTrue("Two activations must produce two distinct objects", first !== second)
        assertNotEquals("Each instance gets its own instanceId", first.instanceId, second.instanceId)
        assertEquals(2, FilterManager.activeInstanceCountFor(prototype.id))
    }

    @Test
    fun `deactivating removes the instance and leaves the layer in place`() {
        val instance = FilterManager.activateFilter(pool()[0])
        FilterManager.deactivateFilter(instance)

        assertTrue(FilterManager.getActiveFilters().isEmpty())
        assertFalse(instance.isActive)
        assertEquals(1, FilterManager.getLayers().size) // layer itself is not removed, just emptied
    }

    @Test
    fun `deactivating one instance leaves a second instance of the same type active`() {
        val prototype = pool()[0]
        val first = FilterManager.activateFilter(prototype)
        val second = FilterManager.activateFilter(prototype)

        FilterManager.deactivateFilter(first)

        assertEquals(listOf(second), FilterManager.getActiveFilters())
        assertEquals(1, FilterManager.activeInstanceCountFor(prototype.id))
    }

    @Test
    fun `moveActiveFilter reorders within a single layer like the old flat stack`() {
        val (a, b, c) = pool()
        val instanceA = FilterManager.activateFilter(a)
        val instanceB = FilterManager.activateFilter(b)
        val instanceC = FilterManager.activateFilter(c)

        FilterManager.moveActiveFilter(0, 2)

        assertEquals(listOf(instanceB, instanceC, instanceA), FilterManager.getActiveFilters())
    }

    @Test
    fun `activateFilter targets the given layer, not always the last one`() {
        // docs/03 Piano v5 J1: before this, activation always landed in the *last*
        // layer regardless of which one the caller meant — the concrete bug behind
        // "layers aren't really independent" (repeated filters landing where unexpected).
        val prototype = pool()[0]
        FilterManager.activateFilter(prototype) // creates and fills LAYER 01
        val firstLayerId = FilterManager.getLayers()[0].id
        FilterManager.addLayer("LAYER 02") // now the last layer, but empty

        val instance = FilterManager.activateFilter(prototype, targetLayerId = firstLayerId)

        assertEquals(2, FilterManager.getLayers()[0].filters.size)
        assertTrue(FilterManager.getLayers()[1].filters.isEmpty())
        assertTrue(FilterManager.getLayers()[0].filters.contains(instance))
    }

    @Test
    fun `activateFilter with an unknown targetLayerId falls back to the default layer`() {
        val prototype = pool()[0]
        FilterManager.addLayer("LAYER 01")
        val secondLayer = FilterManager.addLayer("LAYER 02")

        val instance = FilterManager.activateFilter(prototype, targetLayerId = "does-not-exist")

        assertTrue(secondLayer.filters.contains(instance))
    }

    @Test
    fun `addLayer and moveFilterToLayer move a filter across layers`() {
        val (a, b, _) = pool()
        val instanceA = FilterManager.activateFilter(a)
        val instanceB = FilterManager.activateFilter(b)
        val secondLayer = FilterManager.addLayer("LAYER 02")

        FilterManager.moveFilterToLayer(instanceB, secondLayer.id)

        assertEquals(listOf(instanceA), FilterManager.getLayers()[0].filters)
        assertEquals(listOf(instanceB), FilterManager.getLayers()[1].filters)
        // Flat view still sees both, layer order then within-layer order.
        assertEquals(listOf(instanceA, instanceB), FilterManager.getActiveFilters())
    }

    @Test
    fun `duplicateLayer clones the layer and every filter instance inside it`() {
        // docs/03 Piano v5 J6: overview deck's "Duplicate" action, deferred since H2.
        val (a, b, _) = pool()
        val instanceA = FilterManager.activateFilter(a)
        val instanceB = FilterManager.activateFilter(b)
        val sourceLayerId = FilterManager.getLayers()[0].id

        val duplicate = FilterManager.duplicateLayer(sourceLayerId)

        assertTrue(duplicate != null)
        assertEquals(2, FilterManager.getLayers().size)
        assertEquals(duplicate, FilterManager.getLayers()[1]) // inserted right after the source, not appended
        assertEquals(2, duplicate!!.filters.size)
        assertTrue("Cloned filters must be different objects", duplicate.filters[0] !== instanceA)
        assertTrue(duplicate.filters[1] !== instanceB)
        assertNotEquals(instanceA.instanceId, duplicate.filters[0].instanceId)
        assertEquals(instanceA.id, duplicate.filters[0].id) // same type
    }

    @Test
    fun `duplicateLayer with an unknown id returns null and changes nothing`() {
        FilterManager.addLayer("LAYER 01")

        val result = FilterManager.duplicateLayer("does-not-exist")

        assertNull(result)
        assertEquals(1, FilterManager.getLayers().size)
    }

    @Test
    fun `removeLayer deactivates its filters instead of moving them`() {
        val instance = FilterManager.activateFilter(pool()[0])
        val layerId = FilterManager.getLayers()[0].id

        FilterManager.removeLayer(layerId)

        assertTrue(FilterManager.getLayers().isEmpty())
        assertTrue(FilterManager.getActiveFilters().isEmpty())
        assertFalse(instance.isActive)
    }

    @Test
    fun `deactivateAll clears every layer but keeps layers themselves`() {
        val (a, b, _) = pool()
        val instanceA = FilterManager.activateFilter(a)
        FilterManager.addLayer("LAYER 02")
        FilterManager.moveFilterToLayer(instanceA, FilterManager.getLayers()[1].id)
        val instanceB = FilterManager.activateFilter(b)

        FilterManager.deactivateAll()

        assertTrue(FilterManager.getActiveFilters().isEmpty())
        assertFalse(instanceA.isActive)
        assertFalse(instanceB.isActive)
    }

    @Test
    fun `findFilterById looks up the pool regardless of activation state`() {
        assertEquals("signal_target", FilterManager.findFilterById("signal_target")?.id)
        assertNull(FilterManager.findFilterById("does_not_exist"))
    }

    @Test
    fun `restoreLayers replaces the stack wholesale without re-cloning`() {
        val instance = SignalTargetFilter().also { it.instanceId = "signal_target#restored" }
        val restoredLayer = Layer(id = "layer_a", name = "LAYER 01", filters = mutableListOf(instance))

        FilterManager.restoreLayers(listOf(restoredLayer))

        assertEquals(listOf(instance), FilterManager.getActiveFilters())
        assertTrue(instance.isActive)
    }

    @Test
    fun `restoreLayers bumps the instance sequence past restored ids`() {
        val restoredInstance = SignalTargetFilter().also { it.instanceId = "signal_target#5" }
        FilterManager.restoreLayers(listOf(Layer(id = "layer_a", name = "LAYER 01", filters = mutableListOf(restoredInstance))))

        val newInstance = FilterManager.activateFilter(pool()[0])

        assertNotEquals(
            "A freshly activated instance must never collide with a restored instanceId",
            restoredInstance.instanceId, newInstance.instanceId
        )
    }

    /**
     * `applyFilters()` itself needs a real `Canvas`/`Bitmap` (constructing either
     * throws under the JVM unit test stubs even with `returnDefaultValues`), so its
     * energy math — master × the filter's own curve, replacing the removed layer
     * curve (docs/03 Piano v5 I3) — is covered on-device instead, alongside every
     * other real-pixel behavior in this codebase (`LayerActivationTest`,
     * `MotionRecordingTest`, `FilterSelectionTest`). The pure pieces it composes,
     * `DropCurve.energyAt` and `FrameClock.withEnergyOverride`, are already covered
     * above and in `DropCurveTest`/`FrameClockTest`. The preview-visibility gate
     * (docs/03 Piano v7 K3) is covered on-device too, in `FilterVisibilityToggleTest`.
     */

    @Test
    fun `a freshly activated instance defaults to preview-visible`() {
        val instance = FilterManager.activateFilter(pool()[0])

        assertTrue(instance.isPreviewVisible)
    }

    @Test
    fun `duplicateLayer copies the preview visibility of the original instance`() {
        val instance = FilterManager.activateFilter(pool()[0])
        instance.isPreviewVisible = false
        val layerId = FilterManager.getLayers().first().id

        val duplicate = FilterManager.duplicateLayer(layerId)

        assertFalse(duplicate!!.filters[0].isPreviewVisible)
    }
}
