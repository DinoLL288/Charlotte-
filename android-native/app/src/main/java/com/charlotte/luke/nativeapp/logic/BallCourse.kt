package com.charlotte.luke.nativeapp.logic

import kotlin.math.abs
import kotlin.math.sqrt

// Ball course — physics ported from assets/js/ball-course.js.
// The site builds a course from the 12 emoji stickers, then drops
// balls that bounce off the stickers and roll to the floor. Positions
// are in board pixels; the UI maps them onto a Compose Canvas.

data class BallStickerDef(val id: String, val icon: String, val name: String)

val BALL_COURSE_STICKERS: List<BallStickerDef> = listOf(
    BallStickerDef("heart", "🩷", "Heart"),
    BallStickerDef("star", "⭐", "Star"),
    BallStickerDef("moon", "🌙", "Moon"),
    BallStickerDef("music", "🎵", "Music"),
    BallStickerDef("dice", "🎲", "Dice"),
    BallStickerDef("camera", "📷", "Camera"),
    BallStickerDef("lock", "🔐", "Lock"),
    BallStickerDef("trophy", "🏆", "Trophy"),
    BallStickerDef("wave", "🌊", "Wave"),
    BallStickerDef("fire", "🔥", "Fire"),
    BallStickerDef("rainbow", "🌈", "Rainbow"),
    BallStickerDef("question", "❓", "Mystery"),
)

fun ballCourseStickerById(id: String): BallStickerDef? =
    BALL_COURSE_STICKERS.firstOrNull { it.id == id }

const val BALL_COURSE_STICKER_R = 26f
const val BALL_COURSE_MAX_BALLS = 30
const val BALL_COURSE_GRAVITY = 0.35f
const val BALL_COURSE_BOUNCE_FLOOR = 0.72f
const val BALL_COURSE_BOUNCE_STICKER = 0.8f
const val BALL_COURSE_REST_VY = 0.7f
const val BALL_COURSE_REST_TTL_MS = 4000f

// A placed sticker, stored normalised 0–1 so the course survives any
// screen width (the site stores pixels; the course is per device
// either way, so fractions are the safer native shape).
data class PlacedSticker(val uid: Long, val id: String, val x: Float, val y: Float)

data class CourseBall(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val r: Float,
    val hue: Float,
    var restMs: Float = 0f,
)

fun ballCourseCollideCircle(ball: CourseBall, cx: Float, cy: Float, cr: Float, bounce: Float) {
    val dx = ball.x - cx
    val dy = ball.y - cy
    val minDist = ball.r + cr
    val distSq = dx * dx + dy * dy
    if (distSq >= minDist * minDist || distSq == 0f) return
    val dist = sqrt(distSq)
    val nx = dx / dist
    val ny = dy / dist
    ball.x = cx + nx * minDist
    ball.y = cy + ny * minDist
    val vel = ball.vx * nx + ball.vy * ny
    if (vel < 0) {
        val j = -(1 + bounce) * vel
        ball.vx += j * nx
        ball.vy += j * ny
    }
}

// One physics step for one ball. dtMs is the frame time in ms.
fun ballCourseStep(ball: CourseBall, dtMs: Float, width: Float, height: Float, stickersPx: List<Pair<Float, Float>>) {
    val k = dtMs / 16.667f
    ball.vy += BALL_COURSE_GRAVITY * k
    ball.vx *= Math.pow(0.999, k.toDouble()).toFloat()
    ball.x += ball.vx * k
    ball.y += ball.vy * k

    // Walls and ceiling.
    if (ball.x < ball.r) { ball.x = ball.r; ball.vx = abs(ball.vx) * BALL_COURSE_BOUNCE_FLOOR }
    if (ball.x > width - ball.r) { ball.x = width - ball.r; ball.vx = -abs(ball.vx) * BALL_COURSE_BOUNCE_FLOOR }
    if (ball.y < ball.r) { ball.y = ball.r; ball.vy = abs(ball.vy) * BALL_COURSE_BOUNCE_FLOOR }

    // Floor.
    if (ball.y >= height - ball.r) {
        ball.y = height - ball.r
        if (abs(ball.vy) < BALL_COURSE_REST_VY && abs(ball.vx) < 0.4f) {
            ball.vy = 0f
            ball.vx *= 0.9f
            ball.restMs += dtMs
        } else {
            ball.vy = -abs(ball.vy) * BALL_COURSE_BOUNCE_FLOOR
            ball.restMs = 0f
        }
    } else {
        ball.restMs = 0f
    }

    // Stickers are bumpers — balls bounce off them.
    for ((sx, sy) in stickersPx) {
        ballCourseCollideCircle(ball, sx, sy, BALL_COURSE_STICKER_R, BALL_COURSE_BOUNCE_STICKER)
    }
}

fun ballCourseCollideBalls(a: CourseBall, b: CourseBall) {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val minDist = a.r + b.r
    val distSq = dx * dx + dy * dy
    if (distSq >= minDist * minDist || distSq == 0f) return
    val dist = sqrt(distSq)
    val nx = dx / dist
    val ny = dy / dist
    val overlap = minDist - dist
    a.x -= nx * overlap * 0.5f
    a.y -= ny * overlap * 0.5f
    b.x += nx * overlap * 0.5f
    b.y += ny * overlap * 0.5f
    val vel = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny
    if (vel < 0) {
        val j = -(1 + 0.8f) * vel * 0.5f
        a.vx -= j * nx; a.vy -= j * ny
        b.vx += j * nx; b.vy += j * ny
    }
}

fun ballCourseIsResting(ball: CourseBall): Boolean = ball.restMs >= BALL_COURSE_REST_TTL_MS
