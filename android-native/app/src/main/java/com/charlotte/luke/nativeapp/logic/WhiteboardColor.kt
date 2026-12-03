package com.charlotte.luke.nativeapp.logic

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Free-form whiteboard colour picker — pure HSV <-> hex, ported from
// the site's <input type="color"> (whiteboard.html). The site stores
// colours as "#rrggbb" hex, and picking any colour switches to the pen
// tool; the native picker is three sliders (hue 0–360, saturation and
// value 0–1) over the same hex. Hue is 0–360, saturation and value
// are 0–1; hex is always lowercase "#rrggbb".

/** "#rrggbb" for a hue/saturation/value colour. */
fun whiteboardHsvToHex(hue: Float, saturation: Float, value: Float): String {
    val h = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)
    val c = v * s
    val x = c * (1 - abs((h / 60f) % 2f - 1))
    val m = v - c
    val (r, g, b) = when {
        h < 60 -> Triple(c, x, 0f)
        h < 120 -> Triple(x, c, 0f)
        h < 180 -> Triple(0f, c, x)
        h < 240 -> Triple(0f, x, c)
        h < 300 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun byte(f: Float) = ((f + m) * 255f).roundToInt().coerceIn(0, 255)
    return "#%02x%02x%02x".format(byte(r), byte(g), byte(b))
}

/** Hue (0–360), saturation (0–1) and value (0–1) for a "#rrggbb" colour. */
fun whiteboardHexToHsv(hex: String): Triple<Float, Float, Float> {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6) return Triple(0f, 0f, 0f)
    val r = clean.substring(0, 2).toIntOrNull(16)?.div(255f) ?: return Triple(0f, 0f, 0f)
    val g = clean.substring(2, 4).toIntOrNull(16)?.div(255f) ?: return Triple(0f, 0f, 0f)
    val b = clean.substring(4, 6).toIntOrNull(16)?.div(255f) ?: return Triple(0f, 0f, 0f)
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val delta = maxC - minC
    val hue = when {
        delta == 0f -> 0f
        maxC == r -> (60f * ((g - b) / delta) + 360f) % 360f
        maxC == g -> 60f * ((b - r) / delta) + 120f
        else -> 60f * ((r - g) / delta) + 240f
    }
    val saturation = if (maxC == 0f) 0f else delta / maxC
    return Triple(hue, saturation, maxC)
}
