package com.charlotte.luke.nativeapp.logic

// Background cut-out for photo stickers (Batch F3).
//
// What the website does (assets/js/photo-stickers.js): the cut-out runs
// through @imgly/background-removal 1.5.5, an ISNet model
// (isnet_quint8, ~40 MB) loaded on demand from jsDelivr and run in the
// browser with ONNX Runtime Web. There is no Android build of that
// library, and bundling the same 40 MB model into the app would bloat
// the install on a 4 GB phone — so the native cut-out uses the option
// Google built for exactly this job instead: ML Kit Subject
// Segmentation (play-services-mlkit-subject-segmentation, 16.0.0-beta1).
//
// Why ML Kit fits this phone:
// - The model is unbundled: it lives in Google Play services, not in
//   the APK (~200 KB app-size impact), and downloads on first use —
//   the same on-demand shape as the website, with nothing big stored
//   in the app. No 40 MB download is bundled, and no big model ever
//   sits in the app's RAM; inference runs on a 512px image, a few MB
//   of bitmaps at a time.
// - It segments people, pets and objects — the subjects a sticker is
//   made of — and Google documents sticker creation as its use case.
//   It is still beta (16.0.0-beta1, unchanged since Nov 2023), and it
//   is not the same model as the website's ISNet: fine hair and fur
//   and busy edges are where it is weakest, and it can miss a subject
//   entirely on a photo with no clear foreground. Anything it cannot
//   cut out falls back to the whole photo, exactly like the website.
// - It needs Google Play services on the phone (the moto g04 has it)
//   and a network connection the first time, while the model
//   downloads. After that it runs fully on-device.
// - The ONNX alternative (ONNX Runtime Android + the same isnet
//   model) was checked and not used: the model would have to be
//   bundled (~40 MB APK growth) or downloaded from a third-party host
//   on first use, and the runtime + preprocessing would be hand-rolled
//   for a result no better than the maintained ML Kit path.
//
// The ML Kit call itself lives in data/SubjectCutout.kt. This file
// holds only the pure maths, so it can be unit-tested on the JVM:
// turning the foreground confidence mask (one float per pixel, 0..1)
// into an alpha channel, and deciding whether a subject was found at
// all (a request made before the Play services model has finished
// downloading produces an empty mask — that must read as "not ready
// yet", never as a blank sticker).

/** Longest side, in pixels, of the image fed to the segmenter. The
 * website's model resizes to 1024px internally and the sticker is at
 * most 512px anyway; 512px keeps the work small on a 4 GB phone and
 * matches the largest sticker size. */
const val CUTOUT_MAX_SIDE = 512

/** A mask counts as "a subject was found" when at least this fraction
 * of its pixels are confidently foreground (> 0.5). Set low on
 * purpose: a small subject (a ring, a pet in the corner) is still a
 * subject, but an empty mask from a model that has not downloaded yet
 * is 0.0 and must not pass. */
const val CUTOUT_MIN_SUBJECT_COVERAGE = 0.001f

/** Confidence (0..1) to an alpha byte (0..255). The raw confidence is
 * the alpha, so soft edges stay soft instead of being cut to a hard
 * threshold the way a > 0.5 test would. */
fun confidenceToAlpha(confidence: Float): Int =
    (confidence * 255f).toInt().coerceIn(0, 255)

/**
 * Paint a confidence mask onto ARGB pixels: each pixel keeps its RGB
 * and takes its alpha from the mask. [pixels] and [mask] must cover
 * the same image (same length, row-major); a mismatch is a caller
 * bug, so it throws rather than silently producing a wrong sticker.
 */
fun applyMaskToPixels(pixels: IntArray, mask: FloatArray): IntArray {
    require(pixels.size == mask.size) {
        "Mask (${mask.size} pixels) does not match the image (${pixels.size} pixels)."
    }
    return IntArray(pixels.size) { i ->
        val rgb = pixels[i] and 0x00FFFFFF
        (confidenceToAlpha(mask[i]) shl 24) or rgb
    }
}

/** Fraction of mask pixels confidently foreground (> 0.5). */
fun cutoutSubjectCoverage(mask: FloatArray): Float {
    if (mask.isEmpty()) return 0f
    var confident = 0
    for (confidence in mask) if (confidence > 0.5f) confident++
    return confident.toFloat() / mask.size
}

/** True when the mask holds a real subject — false for an empty mask
 * (no subject in the photo, or the model still downloading). */
fun cutoutFoundSubject(mask: FloatArray): Boolean =
    cutoutSubjectCoverage(mask) >= CUTOUT_MIN_SUBJECT_COVERAGE

/** How a transparent cut-out bitmap is encoded for the sticker
 * import. Lossless WebP keeps the file small and preserves the alpha
 * channel, but it only exists from API 30; older phones get PNG,
 * which always preserves alpha. Lossy WebP is never used here: it
 * would smear the alpha edge the cut-out just made. */
enum class CutoutEncode(val mime: String, val dataUrlPrefix: String) {
    WEBP_LOSSLESS("image/webp", "data:image/webp;base64,"),
    PNG("image/png", "data:image/png;base64,"),
}

fun cutoutEncodeFor(sdkInt: Int): CutoutEncode =
    if (sdkInt >= 30) CutoutEncode.WEBP_LOSSLESS else CutoutEncode.PNG
