package com.programminghut.pose_detection.effects

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * docs/03 Piano v7 K6 (punto 7): testo come oggetto animabile — solo la parte pura,
 * senza toccare `FilterParameter.Text.serialize()/deserialize()`. Quei due usano
 * `android.util.Base64`, che sotto `unitTests.returnDefaultValues = true`
 * (`build.gradle`) restituisce `null` invece di codificare/decodificare per davvero
 * — stessa categoria di sorpresa già trovata con `RectF` in K3
 * (`RoiPoseMapperTest`), un'altra classe Android il cui stub JVM non fa quello che
 * il nome suggerirebbe. Il round-trip vero è verificato su device, in
 * `TextOverlayRenderTest`. Il rendering (disegno del testo, banda, drag) serve un
 * `Canvas` reale, coperto anche lì.
 */
class TextOverlayFilterTest {

    @Test
    fun `registers with a sensible default text and style`() {
        val filter = TextOverlayFilter()

        assertEquals("TEXT", (filter.parameters["text"] as FilterParameter.Text).value)
        assertEquals(0, (filter.parameters["style"] as FilterParameter.Choice).selectedIndex)
    }

    @Test
    fun `deserialize falls back to the current value on malformed input, never crashes`() {
        // Doesn't actually exercise a working Base64.decode (see class doc) — this
        // path only proves the try/catch fallback holds, which is still real
        // coverage: malformed persisted text must never crash a restore.
        val param = FilterParameter.Text("text", "Testo", "desc", "ORIGINAL")

        param.deserialize("not valid base64!!! ###")

        assertEquals("ORIGINAL", param.value)
    }

    @Test
    fun `reset restores the default text`() {
        val filter = TextOverlayFilter()
        (filter.parameters["text"] as FilterParameter.Text).value = "CHANGED"

        filter.resetParameters()

        assertEquals("TEXT", (filter.parameters["text"] as FilterParameter.Text).value)
    }

    @Test
    fun `updateParameter accepts a String for the text parameter`() {
        val filter = TextOverlayFilter()

        filter.updateParameter("text", "NEW VALUE")

        assertEquals("NEW VALUE", (filter.parameters["text"] as FilterParameter.Text).value)
    }
}
