package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.logic.CutoutEncode
import com.charlotte.luke.nativeapp.logic.applyMaskToPixels
import com.charlotte.luke.nativeapp.logic.confidenceToAlpha
import com.charlotte.luke.nativeapp.logic.cutoutEncodeFor
import com.charlotte.luke.nativeapp.logic.cutoutFoundSubject
import com.charlotte.luke.nativeapp.logic.cutoutSubjectCoverage
import com.charlotte.luke.nativeapp.logic.watchUrl
import com.charlotte.luke.nativeapp.logic.watchUrlAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch F3 — YouTube start-at-position, and the ML Kit cut-out's
 * pure mask maths (logic/Cutout.kt). The ML Kit call itself
 * (data/SubjectCutout.kt) needs Play services and cannot run in a
 * unit test; what is tested here is everything around it that can
 * be wrong on the JVM: the confidence-to-alpha mapping, the mask
 * compositing, the "did we find a subject" check that tells a
 * still-downloading model apart from a real result, the
 * alpha-preserving encode choice, and the watch URL with a start
 * time.
 */
class BatchF3Test {

    // ---- confidenceToAlpha: raw confidence is the alpha ----

    @Test
    fun alphaIsZeroForBackground() {
        assertEquals(0, confidenceToAlpha(0f))
    }

    @Test
    fun alphaIsFullForConfidentForeground() {
        assertEquals(255, confidenceToAlpha(1f))
    }

    @Test
    fun alphaIsHalfForHalfConfidence() {
        assertEquals(127, confidenceToAlpha(0.5f))
    }

    @Test
    fun alphaClampsOutsideZeroToOne() {
        assertEquals(0, confidenceToAlpha(-0.5f))
        assertEquals(255, confidenceToAlpha(1.5f))
    }

    // ---- applyMaskToPixels: RGB kept, alpha from the mask ----

    @Test
    fun maskPaintsAlphaAndKeepsColour() {
        // Opaque red, green and blue pixels under a varied mask.
        val pixels = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt())
        val mask = floatArrayOf(1f, 0.5f, 0f)
        val out = applyMaskToPixels(pixels, mask)
        assertEquals(0xFFFF0000.toInt(), out[0])
        assertEquals(0x7F00FF00.toInt(), out[1])
        assertEquals(0x000000FF.toInt(), out[2])
    }

    @Test
    fun softEdgesStaySoftInsteadOfThresholded() {
        // A 0.9-confidence edge pixel keeps most of its alpha (229);
        // a hard > 0.5 cut would have made it fully opaque (255).
        val out = applyMaskToPixels(intArrayOf(0xFFFFFFFF.toInt()), floatArrayOf(0.9f))
        assertEquals(0xE5FFFFFF.toInt(), out[0])
    }

    @Test(expected = IllegalArgumentException::class)
    fun maskSizeMismatchThrowsInsteadOfMisaligning() {
        applyMaskToPixels(intArrayOf(0xFFFFFFFF.toInt()), floatArrayOf(1f, 1f))
    }

    // ---- cutoutFoundSubject: empty mask means "not ready", not "blank" ----

    @Test
    fun emptyMaskIsNoSubject() {
        // What a request made before the Play services model has
        // finished downloading looks like: all zeros.
        assertFalse(cutoutFoundSubject(FloatArray(512 * 512)))
        assertEquals(0f, cutoutSubjectCoverage(FloatArray(100)), 0f)
    }

    @Test
    fun tinySubjectStillCounts() {
        // A small subject (a ring, a pet in the corner) is still a
        // subject: 0.1% coverage is the bar, not 10%.
        val mask = FloatArray(10_000)
        mask[0] = 1f; mask[1] = 1f; mask[2] = 1f; mask[3] = 1f; mask[4] = 1f
        mask[5] = 1f; mask[6] = 1f; mask[7] = 1f; mask[8] = 1f; mask[9] = 1f
        assertTrue(cutoutFoundSubject(mask))
        assertEquals(0.001f, cutoutSubjectCoverage(mask), 0.0001f)
    }

    @Test
    fun fullSubjectIsFullCoverage() {
        assertEquals(1f, cutoutSubjectCoverage(FloatArray(100) { 0.9f }), 0f)
        assertTrue(cutoutFoundSubject(FloatArray(100) { 0.9f }))
    }

    @Test
    fun lowConfidencePixelsDoNotCountAsSubject() {
        // Uncertain pixels (0.4) are not a subject on their own.
        assertFalse(cutoutFoundSubject(FloatArray(100) { 0.4f }))
        assertEquals(0f, cutoutSubjectCoverage(FloatArray(100) { 0.4f }), 0f)
    }

    // ---- cutoutEncodeFor: lossless WebP where it exists, PNG below ----

    @Test
    fun losslessWebPFromApi30() {
        assertEquals(CutoutEncode.WEBP_LOSSLESS, cutoutEncodeFor(30))
        assertEquals(CutoutEncode.WEBP_LOSSLESS, cutoutEncodeFor(34))
        assertEquals("data:image/webp;base64,", CutoutEncode.WEBP_LOSSLESS.dataUrlPrefix)
    }

    @Test
    fun pngBelowApi30() {
        assertEquals(CutoutEncode.PNG, cutoutEncodeFor(29))
        assertEquals(CutoutEncode.PNG, cutoutEncodeFor(26))
        assertEquals("data:image/png;base64,", CutoutEncode.PNG.dataUrlPrefix)
    }

    // ---- watchUrlAt: start at the shared position ----

    @Test
    fun zeroSecondsIsAPlainWatchUrl() {
        assertEquals(watchUrl("dQw4w9WgXcQ"), watchUrlAt("dQw4w9WgXcQ", 0.0))
        assertEquals(watchUrl("dQw4w9WgXcQ"), watchUrlAt("dQw4w9WgXcQ", -5.0))
    }

    @Test
    fun startTimeIsWholeSeconds() {
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=90s",
            watchUrlAt("dQw4w9WgXcQ", 90.0),
        )
        // Fractional seconds truncate: the player only takes whole ones.
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=90s",
            watchUrlAt("dQw4w9WgXcQ", 90.9),
        )
    }
}
