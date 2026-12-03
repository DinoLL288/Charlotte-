package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.onSizeChanged
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.data.SavedBallSticker
import com.charlotte.luke.nativeapp.logic.BALL_COURSE_MAX_BALLS
import com.charlotte.luke.nativeapp.logic.BALL_COURSE_REST_TTL_MS
import com.charlotte.luke.nativeapp.logic.BALL_COURSE_STICKERS
import com.charlotte.luke.nativeapp.logic.CourseBall
import com.charlotte.luke.nativeapp.logic.PlacedSticker
import com.charlotte.luke.nativeapp.logic.ballCourseCollideBalls
import com.charlotte.luke.nativeapp.logic.ballCourseIsResting
import com.charlotte.luke.nativeapp.logic.ballCourseStickerById
import com.charlotte.luke.nativeapp.logic.ballCourseStep
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Ball course (ball-course.html + assets/js/ball-course.js). Build a
 * course from the site's 12 emoji stickers — tap one in the tray to
 * add it, drag it where you want, tap × to remove it — then drop
 * balls from the top: they fall, bounce off the stickers, and roll
 * down to the floor. The course is saved per user on this device.
 * Physics are a straight port of the site's (gravity 0.35, floor
 * bounce 0.72, sticker bounce 0.8, resting balls fade after 4s),
 * run on a Compose Canvas — no physics engine.
 */
@Composable
fun BallCourseScreen(user: String) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val gameStore = remember { LocalGameStore(context) }
    val stickers = remember {
        mutableStateListOf<PlacedSticker>().apply {
            addAll(
                gameStore.loadBallCourse(user).mapNotNull { saved ->
                    val def = ballCourseStickerById(saved.id) ?: return@mapNotNull null
                    PlacedSticker(
                        uid = Random.nextLong(),
                        id = def.id,
                        x = saved.x.coerceIn(0f, 1f),
                        y = saved.y.coerceIn(0f, 1f),
                    )
                },
            )
        }
    }
    // Balls are plain mutable objects; `tick` is bumped every frame
    // so the Canvas redraws. (A lazy list of tiny boxes would cost
    // far more on a 4 GB phone than one Canvas draw.)
    val balls = remember { mutableListOf<CourseBall>() }
    var tick by remember { mutableStateOf(0) }
    var uidCounter by remember { mutableStateOf(1L) }
    var fieldW by remember { mutableStateOf(0f) }
    var fieldH by remember { mutableStateOf(0f) }
    val stickerRPx = with(density) { 26.dp.toPx() }

    fun save() {
        gameStore.saveBallCourse(
            user,
            stickers.map { SavedBallSticker(id = it.id, x = it.x, y = it.y) },
        )
    }

    fun dropBall(count: Int) {
        if (fieldW <= 0f || fieldH <= 0f) return
        repeat(count) {
            if (balls.size >= BALL_COURSE_MAX_BALLS) balls.removeAt(0)
            val r = with(density) { (9f + Random.nextFloat() * 6f).dp.toPx() }
            balls.add(
                CourseBall(
                    x = Random.nextFloat() * (fieldW - 2 * r).coerceAtLeast(1f) + r,
                    y = -r - Random.nextFloat() * 30f,
                    vx = Random.nextFloat() * 1.6f - 0.8f,
                    vy = Random.nextFloat(),
                    r = r,
                    hue = Random.nextFloat() * 360f,
                ),
            )
        }
    }

    // Physics loop — one frame at a time, like the site's
    // requestAnimationFrame loop.
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - last).coerceAtMost(50_000_000L) / 1_000_000f)
            last = now
            if (fieldW > 0f && fieldH > 0f) {
                val stickersPx = stickers.map { (it.x * fieldW) to (it.y * fieldH) }
                for (ball in balls) ballCourseStep(ball, dt, fieldW, fieldH, stickersPx)
                for (i in balls.indices) {
                    for (j in i + 1 until balls.size) ballCourseCollideBalls(balls[i], balls[j])
                }
                // Resting balls fade out after 4s, like the site.
                balls.removeAll { ballCourseIsResting(it) }
            }
            tick++
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Ball course", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                "Build a course from the stickers, then drop balls and watch them bounce. Your course is saved on this phone.",
                color = SiteMuted, fontSize = 13.sp,
            )
        }
        item {
            // The sticker tray — tap to add.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (def in BALL_COURSE_STICKERS) {
                    Text(
                        def.icon,
                        fontSize = 28.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.9f))
                            .padding(8.dp)
                            .clickable {
                                stickers.add(
                                    PlacedSticker(
                                        uid = uidCounter++,
                                        id = def.id,
                                        x = 0.5f + (Random.nextFloat() - 0.5f) * 0.2f,
                                        y = 0.35f + (Random.nextFloat() - 0.5f) * 0.1f,
                                    ),
                                )
                                save()
                            },
                    )
                }
            }
        }
        item {
            Box(
                Modifier.fillMaxWidth().height(480.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFF2FAFE))
                    .onSizeChanged { fieldW = it.width.toFloat(); fieldH = it.height.toFloat() },
            ) {
                // The balls, drawn on one Canvas.
                @Suppress("UNUSED_EXPRESSION")
                tick
                Canvas(Modifier.fillMaxSize()) {
                    for (ball in balls) {
                        val alpha = if (ball.restMs > 0f) {
                            (1f - ball.restMs / BALL_COURSE_REST_TTL_MS).coerceIn(0f, 1f)
                        } else {
                            1f
                        }
                        drawCircle(
                            color = Color.hsl(ball.hue, 0.85f, 0.62f, alpha),
                            radius = ball.r,
                            center = Offset(ball.x, ball.y),
                        )
                        drawCircle(
                            color = Color.hsl(ball.hue, 0.95f, 0.92f, alpha),
                            radius = ball.r * 0.45f,
                            center = Offset(ball.x - ball.r * 0.35f, ball.y - ball.r * 0.4f),
                        )
                    }
                }

                // The placed stickers, draggable, with a × to remove.
                for (sticker in stickers) {
                    val def = ballCourseStickerById(sticker.id) ?: continue
                    Box(
                        Modifier
                            .offset {
                                IntOffset(
                                    (sticker.x * fieldW - stickerRPx).roundToInt(),
                                    (sticker.y * fieldH - stickerRPx).roundToInt(),
                                )
                            }
                            .size(52.dp)
                            .pointerInput(sticker.uid) {
                                detectDragGestures(
                                    onDragEnd = { save() },
                                ) { change, dragAmount ->
                                    change.consume()
                                    val idx = stickers.indexOfFirst { it.uid == sticker.uid }
                                    if (idx < 0) return@detectDragGestures
                                    val cur = stickers[idx]
                                    stickers[idx] = cur.copy(
                                        x = ((cur.x * fieldW + dragAmount.x) / fieldW)
                                            .coerceIn(stickerRPx / fieldW, 1f - stickerRPx / fieldW),
                                        y = ((cur.y * fieldH + dragAmount.y) / fieldH)
                                            .coerceIn(stickerRPx / fieldH, 1f - stickerRPx / fieldH),
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(def.icon, fontSize = 32.sp)
                        Text(
                            "×",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = SiteNavyHeading,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.9f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                .clickable {
                                    stickers.removeAll { it.uid == sticker.uid }
                                    save()
                                },
                        )
                    }
                }

                if (balls.isEmpty() && stickers.isEmpty()) {
                    Text(
                        "Tap a sticker above to start your course, then drop a ball.",
                        color = SiteMuted,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                }
            }
            @Suppress("UNUSED_EXPRESSION")
            tick
            Text("Balls on the course: ${balls.size} · Stickers: ${stickers.size}", color = SiteMuted, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { dropBall(1) },
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    modifier = Modifier.weight(1f),
                ) { Text("Drop a ball") }
                Button(
                    onClick = { dropBall(5) },
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    modifier = Modifier.weight(1f),
                ) { Text("Drop 5 balls") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { balls.clear() },
                    modifier = Modifier.weight(1f),
                ) { Text("Clear balls") }
                OutlinedButton(
                    onClick = {
                        stickers.clear()
                        save()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Clear course") }
            }
        }
    }
}
