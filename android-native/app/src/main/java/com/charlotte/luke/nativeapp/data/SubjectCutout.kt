package com.charlotte.luke.nativeapp.data

import android.content.Context
import android.graphics.Bitmap
import com.charlotte.luke.nativeapp.logic.CUTOUT_MAX_SIDE
import com.charlotte.luke.nativeapp.logic.applyMaskToPixels
import com.charlotte.luke.nativeapp.logic.cutoutFoundSubject
import com.charlotte.luke.nativeapp.logic.stickerDownscaleSize
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentationResult
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Background cut-out via ML Kit Subject Segmentation (see
 * logic/Cutout.kt for why this model and not the website's ISNet).
 * Everything ML Kit touches is in this one object, so the rest of
 * the app only ever sees a Bitmap with a transparent background —
 * or a failure, in which case the caller falls back to the whole
 * photo, exactly like the website does.
 *
 * First-use behaviour, from Google's docs: the model is unbundled
 * (Play services) and downloads the first time the segmenter runs,
 * and requests made before the download has finished produce no
 * results. So a first cut-out can fail with "no subject found" while
 * the model is still downloading — the caller must tell the user to
 * try again in a moment, not treat it as a broken photo. [warmUp]
 * starts that download while the user is still choosing, like the
 * website's warmCutoutTool.
 *
 * Needs Google Play services on the phone. On a phone without it the
 * segmenter fails and the caller falls back to the whole photo.
 */
object SubjectCutout {

    /**
     * Cut the background out of [bitmap] and return the foreground on
     * a transparent background, at most [CUTOUT_MAX_SIDE] px on its
     * longest side. Runs off the main thread. Fails when the model
     * is not ready yet, when no subject is found, or when Play
     * services is unavailable — the caller falls back to the whole
     * photo on any failure.
     */
    suspend fun cutout(
        bitmap: Bitmap,
        onStatus: (String) -> Unit = {},
    ): Result<Bitmap> = withContext(Dispatchers.Default) {
        runCatching {
            onStatus("Getting the cut-out tool ready…")
            val (width, height) = stickerDownscaleSize(bitmap.width, bitmap.height, CUTOUT_MAX_SIDE)
            val scaled = if (width == bitmap.width && height == bitmap.height) {
                bitmap
            } else {
                Bitmap.createScaledBitmap(bitmap, width, height, true)
            }
            try {
                val options = SubjectSegmenterOptions.Builder()
                    .enableForegroundConfidenceMask()
                    .build()
                val segmenter = SubjectSegmentation.getClient(options)
                try {
                    val image = InputImage.fromBitmap(scaled, 0)
                    val result = suspendCancellableCoroutine<SubjectSegmentationResult> { cont ->
                        segmenter.process(image)
                            .addOnSuccessListener { found -> cont.resume(found) }
                            .addOnFailureListener { error -> cont.resumeWithException(error) }
                    }
                    onStatus("Cutting out the background…")
                    val maskBuffer = result.foregroundConfidenceMask
                        ?: throw IllegalStateException("The cut-out tool returned no mask.")
                    val size = scaled.width * scaled.height
                    val mask = FloatArray(size) { i -> maskBuffer.get(i) }
                    if (!cutoutFoundSubject(mask)) {
                        throw IllegalStateException(
                            "No clear subject found — the cut-out model may still be downloading. Try again in a moment.",
                        )
                    }
                    val pixels = IntArray(size)
                    scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
                    Bitmap.createBitmap(
                        applyMaskToPixels(pixels, mask),
                        scaled.width, scaled.height, Bitmap.Config.ARGB_8888,
                    )
                } finally {
                    segmenter.close()
                }
            } finally {
                if (scaled != bitmap) scaled.recycle()
            }
        }
    }

    /**
     * Start the Play services model download in the background while
     * the user is still choosing whole vs cut-out, like the website
     * warming its model. Runs a throwaway inference on a tiny bitmap
     * and ignores the result entirely: the point is the download the
     * first process() call triggers, not the output. Never throws.
     */
    suspend fun warmUp() {
        runCatching {
            val tiny = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
            try {
                cutout(tiny)
            } finally {
                tiny.recycle()
            }
        }
    }
}
