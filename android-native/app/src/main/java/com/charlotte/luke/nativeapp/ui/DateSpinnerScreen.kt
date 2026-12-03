package com.charlotte.luke.nativeapp.ui

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.SpinnerStore
import com.charlotte.luke.nativeapp.logic.DEFAULT_DATE_IDEAS
import com.charlotte.luke.nativeapp.logic.DateIdea
import com.charlotte.luke.nativeapp.logic.MAX_DATE_IDEAS
import com.charlotte.luke.nativeapp.logic.SPINNER_CATEGORIES
import com.charlotte.luke.nativeapp.logic.filterIdeas
import com.charlotte.luke.nativeapp.logic.isDuplicateIdea
import com.charlotte.luke.nativeapp.logic.pickIndex
import com.charlotte.luke.nativeapp.logic.segmentForRotation
import com.charlotte.luke.nativeapp.logic.spinTargetRotation
import com.charlotte.luke.nativeapp.logic.splitLabel
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch
import kotlin.math.PI

// Segment colours from date-spinner.js.
private val SEGMENT_COLOURS = listOf(
    Color(0xFFF6C9D4), Color(0xFFC3E6FB), Color(0xFFFFF3C4),
    Color(0xFFD9F2D0), Color(0xFFE8D5F2), Color(0xFFFFE0B8),
)

@Composable
fun DateSpinnerScreen() {
    val context = LocalContext.current
    val store = remember { SpinnerStore(context) }
    var category by remember { mutableStateOf("all") }
    var customIdeas by remember { mutableStateOf(store.loadCustomIdeas()) }
    var plan by remember { mutableStateOf(store.loadPlan()) }
    var status by remember { mutableStateOf("Tap Spin and let the wheel decide. 🎡") }
    var result by remember { mutableStateOf<DateIdea?>(null) }
    var spinning by remember { mutableStateOf(false) }
    var newIdea by remember { mutableStateOf("") }
    var newCategory by remember { mutableStateOf("home") }
    val rotation = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    fun allIdeas(): List<DateIdea> = (DEFAULT_DATE_IDEAS + customIdeas).take(MAX_DATE_IDEAS)
    val visibleIdeas = filterIdeas(allIdeas(), category)

    fun spin() {
        if (spinning || visibleIdeas.size < 2) {
            if (visibleIdeas.size < 2) status = "Add at least two ideas to spin the wheel."
            return
        }
        spinning = true
        result = null
        status = "Spinning…"
        val index = pickIndex(visibleIdeas.size)
        val target = spinTargetRotation(rotation.value, index, visibleIdeas.size, 5)
        scope.launch {
            // Same easing as the website: 4s cubic-bezier(.12,.8,.08,1).
            rotation.animateTo(
                target,
                animationSpec = tween(4000, easing = CubicBezierEasing(0.12f, 0.8f, 0.08f, 1f)),
            )
            spinning = false
            val landed = segmentForRotation(rotation.value, visibleIdeas.size)
            val idea = visibleIdeas.getOrNull(landed) ?: visibleIdeas[index]
            result = idea
            status = "The wheel has spoken! 🎉"
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Date Night Spinner 🎡", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Can't decide what to do together? Spin the wheel and let fate pick tonight's plan.", color = SiteMuted)
        }
        plan?.let { locked ->
            item {
                SiteCard {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("💕 Tonight's plan: $locked", fontWeight = FontWeight.Bold, color = SiteNavyHeading, modifier = Modifier.weight(1f))
                        TextButton(onClick = { store.clearPlan(); plan = null }) { Text("Change it", color = SiteMuted) }
                    }
                }
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SPINNER_CATEGORIES.forEach { cat ->
                            FilterChip(
                                selected = category == cat.id,
                                onClick = { if (!spinning) { category = cat.id; scope.launch { rotation.snapTo(0f) } } },
                                label = { Text("${cat.emoji} ${cat.label}") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SiteBlue,
                                    selectedLabelColor = Color.White,
                                    containerColor = Color.White,
                                    labelColor = SiteNavyHeading,
                                ),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    // The wheel: segments clockwise from the top, pointer at
                    // the top — drawn like the website's canvas wheel.
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(modifier = Modifier.size(320.dp), contentAlignment = Alignment.TopCenter) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .aspectRatio(1f)
                                    .rotate(rotation.value),
                            ) {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val radius = size.minDimension / 2f - 4f
                                if (visibleIdeas.isEmpty()) return@Canvas
                                val seg = (2 * PI / visibleIdeas.size).toFloat()
                                visibleIdeas.forEachIndexed { i, idea ->
                                    val start = i * seg - PI.toFloat() / 2f
                                    drawArc(
                                        color = SEGMENT_COLOURS[i % SEGMENT_COLOURS.size],
                                        startAngle = Math.toDegrees(start.toDouble()).toFloat(),
                                        sweepAngle = Math.toDegrees(seg.toDouble()).toFloat(),
                                        useCenter = true,
                                        topLeft = Offset(cx - radius, cy - radius),
                                        size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                                    )
                                    drawArc(
                                        color = Color.White.copy(alpha = 0.9f),
                                        startAngle = Math.toDegrees(start.toDouble()).toFloat(),
                                        sweepAngle = Math.toDegrees(seg.toDouble()).toFloat(),
                                        useCenter = true,
                                        topLeft = Offset(cx - radius, cy - radius),
                                        size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                                        style = Stroke(width = 2f),
                                    )
                                    // Label near the rim, where the segment
                                    // is widest: emoji + up to two lines.
                                    val mid = start + seg / 2f
                                    drawContext.canvas.nativeCanvas.apply {
                                        val paint = Paint().apply {
                                            color = Color(0xFF123A58).toArgb()
                                            textAlign = Paint.Align.CENTER
                                            isAntiAlias = true
                                        }
                                        save()
                                        // Rotate so text reads outwards from the hub.
                                        val angleDeg = Math.toDegrees((mid + PI.toFloat() / 2f).toDouble()).toFloat()
                                        rotate(angleDeg, cx, cy)
                                        paint.textSize = 20f * density
                                        drawText(idea.emoji, cx, cy - radius * 0.60f, paint)
                                        paint.textSize = 13f * density
                                        paint.isFakeBoldText = true
                                        val lines = splitLabel(idea.label)
                                        val lineGap = 14f * density
                                        val firstY = cy - radius * 0.82f - (lines.size - 1) * lineGap / 2f
                                        lines.forEachIndexed { li, line ->
                                            drawText(line, cx, firstY + li * lineGap, paint)
                                        }
                                        restore()
                                    }
                                }
                                // Hub cap.
                                drawCircle(color = Color(0xFF143F5F), radius = 22f, center = Offset(cx, cy))
                            }
                            // Pointer triangle at the top.
                            Canvas(modifier = Modifier.size(28.dp, 26.dp)) {
                                val path = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(0f, 0f)
                                    lineTo(size.width, 0f)
                                    lineTo(size.width / 2f, size.height)
                                    close()
                                }
                                drawPath(path, Color(0xFFE74C3C))
                            }
                        }
                    }
                    Text(
                        "${visibleIdeas.size} ${if (visibleIdeas.size == 1) "idea" else "ideas"} on the wheel",
                        color = SiteMuted, fontSize = 14.sp,
                    )
                    Text(status, color = SiteMuted, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = ::spin,
                            enabled = !spinning && visibleIdeas.size >= 2,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        ) { Text("Spin the wheel 🎡") }
                        if (result != null) {
                            OutlinedButton(onClick = ::spin, enabled = !spinning, shape = RoundedCornerShape(999.dp)) {
                                Text("Spin again")
                            }
                        }
                    }
                    result?.let { idea ->
                        SiteCard {
                            SiteCardInner {
                                Text(idea.emoji, fontSize = 40.sp)
                                Text(idea.label, fontFamily = FontFamily.Serif, fontSize = 24.sp, color = SiteNavyHeading)
                                Text(idea.line, color = SiteMuted)
                                Button(
                                    onClick = {
                                        val text = "${idea.emoji} ${idea.label}"
                                        store.savePlan(text)
                                        plan = text
                                        status = "Locked in! See you there. 💕"
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                ) { Text("That's the one! 💕") }
                            }
                        }
                    }
                }
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text("Add your own idea 💡", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                    Text("Got a date idea of your own? Put it on the wheel — it stays on this device.", color = SiteMuted, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newIdea,
                            onValueChange = { newIdea = it },
                            label = { Text("e.g. Bake brownies") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SiteBlue,
                                unfocusedBorderColor = Color(0xFFC3D1DA),
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color.White,
                            ),
                            shape = RoundedCornerShape(12.dp),
                        )
                        OutlinedButton(
                            onClick = {
                                newCategory = when (newCategory) {
                                    "home" -> "out"
                                    "out" -> "treats"
                                    else -> "home"
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                when (newCategory) {
                                    "home" -> "🏠 Cosy at home"
                                    "out" -> "🌳 Out & about"
                                    else -> "🍦 Sweet treats"
                                },
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val label = newIdea.trim()
                            if (label.isEmpty()) { status = "Type an idea first!"; return@Button }
                            val ideas = allIdeas()
                            if (ideas.size >= MAX_DATE_IDEAS) { status = "The wheel is full (12 ideas max) — remove one first."; return@Button }
                            if (isDuplicateIdea(ideas, label)) { status = "That idea is already on the wheel!"; return@Button }
                            val catLabel = SPINNER_CATEGORIES.firstOrNull { it.id == newCategory }?.label ?: "Cosy at home"
                            val added = customIdeas + DateIdea(
                                label = label,
                                emoji = "💡",
                                category = newCategory,
                                line = "Your idea — ${catLabel.lowercase()}, your rules!",
                                custom = true,
                            )
                            customIdeas = added
                            store.saveCustomIdeas(added)
                            newIdea = ""
                            status = "\"$label\" is on the wheel now! 🎡"
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    ) { Text("Add to wheel") }
                    if (customIdeas.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            customIdeas.forEach { idea ->
                                OutlinedButton(
                                    onClick = {
                                        customIdeas = customIdeas - idea
                                        store.saveCustomIdeas(customIdeas - idea)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                ) { Text("${idea.emoji} ${idea.label} ×") }
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }
}
