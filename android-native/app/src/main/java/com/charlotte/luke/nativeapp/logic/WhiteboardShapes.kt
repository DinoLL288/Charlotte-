package com.charlotte.luke.nativeapp.logic

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Whiteboard shape geometry — pure functions ported from
// assets/js/whiteboard-shapes.js. A shape is stored as an ordinary
// stroke (a list of normalised [x, y] points), so shapes save, sync,
// undo and erase exactly like freehand lines. The board is not square,
// so circles and arrowheads are worked out in a space where one unit
// is the same on screen in both directions: X = x * aspect, Y = y,
// where aspect = board width / board height.

fun isWhiteboardShapeTool(tool: String): Boolean =
    tool == "line" || tool == "rect" || tool == "circle" || tool == "arrow"

// A tap (no real drag) is a dot, not an invisible shape.
private fun isTap(a: Pair<Float, Float>, b: Pair<Float, Float>): Boolean =
    maxOf(kotlin.math.abs(b.first - a.first), kotlin.math.abs(b.second - a.second)) < 0.005f

fun whiteboardLinePoints(a: Pair<Float, Float>, b: Pair<Float, Float>): List<Pair<Float, Float>> =
    listOf(a, b)

fun whiteboardRectPoints(a: Pair<Float, Float>, b: Pair<Float, Float>): List<Pair<Float, Float>> =
    listOf(
        a,
        b.first to a.second,
        b,
        a.first to b.second,
        a,
    )

private const val WHITEBOARD_CIRCLE_SEGMENTS = 48

fun whiteboardCirclePoints(
    a: Pair<Float, Float>,
    b: Pair<Float, Float>,
    aspect: Float,
): List<Pair<Float, Float>> {
    val s = if (aspect > 0) aspect else 1f
    val ax = a.first * s
    val ay = a.second
    val bx = b.first * s
    val by = b.second
    val cx = (ax + bx) / 2
    val cy = (ay + by) / 2
    val r = hypot(bx - ax, by - ay) / 2
    if (r <= 0) return listOf(a)
    val points = mutableListOf<Pair<Float, Float>>()
    for (i in 0..WHITEBOARD_CIRCLE_SEGMENTS) {
        val angle = (i.toFloat() / WHITEBOARD_CIRCLE_SEGMENTS) * PI.toFloat() * 2
        points.add((cx + r * cos(angle)) / s to cy + r * sin(angle))
    }
    return points
}

fun whiteboardArrowPoints(
    a: Pair<Float, Float>,
    b: Pair<Float, Float>,
    aspect: Float,
): List<Pair<Float, Float>> {
    val s = if (aspect > 0) aspect else 1f
    val ax = a.first * s
    val ay = a.second
    val bx = b.first * s
    val by = b.second
    val dx = bx - ax
    val dy = by - ay
    val len = hypot(dx, dy)
    if (len <= 0) return listOf(a)
    val ux = dx / len
    val uy = dy / len
    // The head is a fraction of the shaft, in screen units.
    val headLen = min(0.05f, max(0.015f, len * 0.3f))
    val angle = (25 * PI / 180).toFloat()
    val cosA = cos(angle)
    val sinA = sin(angle)
    // Head edges run from the tip back along the shaft, ±25°.
    fun headPoint(sign: Float): Pair<Float, Float> {
        val backX = -ux
        val backY = -uy
        val rx = backX * cosA - backY * sinA * sign
        val ry = backX * sinA * sign + backY * cosA
        return (bx + rx * headLen) / s to by + ry * headLen
    }
    val h1 = headPoint(1f)
    val h2 = headPoint(-1f)
    // Drawn as one line: shaft, then one head edge, back along it,
    // then the other edge. The retrace is invisible.
    return listOf(a, b, h1, b, h2)
}

// Points for a shape dragged from `a` to `b`, or null for a tool
// that is not a shape. `aspect` is board width / board height.
fun whiteboardShapePoints(
    tool: String,
    a: Pair<Float, Float>,
    b: Pair<Float, Float>,
    aspect: Float,
): List<Pair<Float, Float>>? {
    if (!isWhiteboardShapeTool(tool)) return null
    if (isTap(a, b)) return listOf(a)
    return when (tool) {
        "line" -> whiteboardLinePoints(a, b)
        "rect" -> whiteboardRectPoints(a, b)
        "circle" -> whiteboardCirclePoints(a, b, aspect)
        else -> whiteboardArrowPoints(a, b, aspect)
    }
}
