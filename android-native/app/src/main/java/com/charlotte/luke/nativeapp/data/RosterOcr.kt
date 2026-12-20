package com.charlotte.luke.nativeapp.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Roster screenshot reading via ML Kit Text Recognition v2.
//
// Why ML Kit and not the website's Tesseract.js: the website reads
// the screenshot in the browser with Tesseract.js from a CDN. There
// is no WebView anywhere in this app, and Tesseract.js in a WebView
// is not an option — so the native reader uses the option Google
// built for exactly this job instead.
//
// Why the unbundled (Play services) recognizer and not Tesseract
// Android: the model is unbundled, so it lives in Google Play
// services, not in the APK (~260 KB app-size impact, model downloads
// on first use), the same on-demand shape as the subject-segmentation
// model above — and the same shape as the website, where Tesseract
// downloads its model files the first time it runs. Tesseract Android
// would need its traineddata bundled (~10 MB APK growth) or
// downloaded from a third-party host on first use, plus JNI glue, for
// a result no better than the maintained ML Kit path on phone
// screenshots. The moto g04 has Play services, and minSdk 26 is
// above ML Kit v2's API 23 floor.
//
// Everything ML Kit touches is in this one object, so the rest of
// the app only ever sees the recognised text — or a failure, in
// which case the caller says the reader is not ready yet and the user
// tries again. The screenshot itself is never uploaded, sent or
// stored: it is decoded from the photo picker's Uri, read on the
// phone, and dropped.
//
// First-use behaviour, from Google's docs: the model downloads the
// first time the recogniser runs, so a first scan needs a connection
// and can fail while the model is still downloading — the caller
// must tell the user to try again in a moment, not treat it as a
// broken screenshot. Needs Google Play services on the phone; on a
// phone without it the recogniser fails and the caller says so.
object RosterOcr {

    /** Longest side, in pixels, of the image fed to the recogniser.
     * A phone screenshot is 1080px wide or more; the downscale below
     * keeps the longest side at or above this (a 1080×2400 screenshot
     * stays at 2400px, about 10 MB) so the text stays sharp, while
     * bounding the bitmaps on a 4 GB phone. */
    const val ROSTER_OCR_MAX_SIDE = 2048

    /**
     * Decode screenshot bytes into a Bitmap whose longest side is as
     * close above [ROSTER_OCR_MAX_SIDE] as a power-of-two sample
     * allows. Returns null when the bytes are not a readable image,
     * or when the decode runs out of memory. Bounds are read first so
     * a huge screenshot never lands in memory at full size.
     */
    fun decodeRosterBitmap(bytes: ByteArray): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            if (longest <= 0) return null
            var sample = 1
            // Only halve while halving again would still leave the
            // longest side at or above the target — halving a 2400px
            // screenshot to 1200px would throw OCR sharpness away.
            while (longest / (sample * 2) >= ROSTER_OCR_MAX_SIDE) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Read the text out of [bitmap] and return it. Runs off the main
     * thread. Fails when the model is not ready yet, when Play
     * services is unavailable, or when the image cannot be read —
     * the caller reports that plainly and the password form and the
     * rest of the app are unaffected.
     */
    suspend fun recognizeText(bitmap: Bitmap): Result<String> = withContext(Dispatchers.Default) {
        runCatching {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val image = InputImage.fromBitmap(bitmap, 0)
                suspendCancellableCoroutine<String> { cont ->
                    recognizer.process(image)
                        .addOnSuccessListener { found -> cont.resume(found.text) }
                        .addOnFailureListener { error -> cont.resumeWithException(error) }
                }
            } finally {
                recognizer.close()
            }
        }.onFailure { if (it is CancellationException) throw it }
    }
}
