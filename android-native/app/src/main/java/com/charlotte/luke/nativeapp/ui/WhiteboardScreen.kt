package com.charlotte.luke.nativeapp.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.WhiteboardStroke
import com.charlotte.luke.nativeapp.logic.isWhiteboardShapeTool
import com.charlotte.luke.nativeapp.logic.whiteboardHexToHsv
import com.charlotte.luke.nativeapp.logic.whiteboardHsvToHex
import com.charlotte.luke.nativeapp.logic.whiteboardShapePoints
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

private val WHITEBOARD_COLORS = listOf(
    "#143f5f" to "Navy",
    "#2a78a8" to "Blue",
    "#e56b9d" to "Pink",
    "#2e9e6b" to "Green",
    "#c9a24b" to "Gold",
    "#222222" to "Black",
)

private val WHITEBOARD_SIZES = listOf(
    "Thin" to 0.004,
    "Medium" to 0.009,
    "Thick" to 0.016,
)

private val WHITEBOARD_TOOLS = listOf(
    "pen" to "✏️ Pen",
    "eraser" to "🧽 Eraser",
    "line" to "📏 Line",
    "rect" to "▭ Box",
    "circle" to "⭕ Circle",
    "arrow" to "➡️ Arrow",
)

/**
 * Shared with MainActivity: when the whiteboard goes truly fullscreen
 * the bottom navigation bar (and the Scaffold padding) go away too, so
 * the board is edge-to-edge. Reset when the screen is left.
 */
object WhiteboardFullscreen {
    var isFullscreen by mutableStateOf(false)
}

/** A Compose colour from HSV parts, for the picker gradients. */
private fun whiteboardHsvColor(hue: Float, saturation: Float, value: Float): Color =
    Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value)))

/**
 * Shared whiteboard (whiteboard.html + assets/js/whiteboard.js +
 * functions/api/whiteboard.js). One board Luke and Charlotte both
 * draw on, stored in Cloudflare D1. Pen, eraser, line, box, circle
 * and arrow tools, in any colour from the presets or the free-form
 * hue/saturation/value picker (the site's <input type="color">);
 * points are normalised 0–1 so the drawing looks the same on any
 * screen. Expand takes over the whole screen in immersive mode, like
 * the site's board-expanded — system bars and the app's bottom nav
 * hidden, board edge-to-edge, toolbar pinned at the bottom. The board
 * is polled every 2 seconds, so the other person's strokes appear
 * within a couple of seconds — the same live sync the site has (it
 * polls too; there is no push channel). Strokes save one at a time,
 * in draw order, with retries; undo only ever removes your own last
 * stroke; clearing wipes the board for both of you.
 */
@Composable
fun WhiteboardScreen(repository: CharlotteRepository, user: String) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val strokes = remember { mutableStateListOf<WhiteboardStroke>() }
    val pending = remember { mutableStateListOf<WhiteboardStroke>() }
    val saveQueue = remember { mutableStateListOf<WhiteboardStroke>() }
    var knownIds by remember { mutableStateOf(setOf<String>()) }
    var lastClearedAt by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf("pen") }
    var color by remember { mutableStateOf("#143f5f") }
    var brushSize by remember { mutableStateOf(0.009) }
    var gridOn by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    val (startHue, startSaturation, startValue) = whiteboardHexToHsv("#143f5f")
    var hue by remember { mutableStateOf(startHue) }
    var saturation by remember { mutableStateOf(startSaturation) }
    var brightness by remember { mutableStateOf(startValue) }
    var status by remember { mutableStateOf("Loading…") }
    var boardW by remember { mutableStateOf(0f) }
    var boardH by remember { mutableStateOf(0f) }
    var current by remember { mutableStateOf<WhiteboardStroke?>(null) }
    var anchor by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var drawing by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    // Picking any colour — a preset or the free-form picker — switches
    // to the pen, like the site, and the picker sliders follow a preset.
    fun pickColor(hex: String) {
        color = hex
        tool = "pen"
        val (h, s, v) = whiteboardHexToHsv(hex)
        hue = h
        saturation = s
        brightness = v
    }

    fun applyCustomColor() {
        color = whiteboardHsvToHex(hue, saturation, brightness)
        tool = "pen"
    }

    fun setFullscreen(on: Boolean) {
        fullscreen = on
        WhiteboardFullscreen.isFullscreen = on
    }

    val activity = LocalContext.current as? Activity
    // True fullscreen (whiteboard.html body.board-expanded): hide the
    // system bars and go edge-to-edge; the app's bottom nav is hidden
    // by MainActivity through WhiteboardFullscreen. Back (or Shrink)
    // brings everything back, and leaving the screen restores the bars.
    DisposableEffect(fullscreen) {
        val window = activity?.window
        if (window != null) {
            if (fullscreen) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    hide(WindowInsetsCompat.Type.systemBars())
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                WindowCompat.setDecorFitsSystemWindows(window, true)
                WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            window?.let {
                WindowCompat.setDecorFitsSystemWindows(it, true)
                WindowInsetsControllerCompat(it, it.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose { WhiteboardFullscreen.isFullscreen = false }
    }
    BackHandler(enabled = fullscreen) { setFullscreen(false) }

    fun countsText(): String {
        val luke = strokes.count { it.author == "Luke" }
        val charlotte = strokes.count { it.author == "Charlotte" }
        return "Luke: $luke strokes · Charlotte: $charlotte strokes"
    }

    fun processSaveQueue() {
        if (saving || saveQueue.isEmpty()) return
        saving = true
        scope.launch {
            var attempts = 0
            while (saveQueue.isNotEmpty()) {
                val stroke = saveQueue.first()
                status = "Saving…"
                val result = repository.addWhiteboardStroke(user, stroke)
                if (result.isSuccess) {
                    val res = result.getOrNull()!!
                    pending.removeAll { it.id == stroke.id }
                    knownIds = knownIds + stroke.id
                    strokes.clear()
                    strokes.addAll(res.strokes)
                    res.strokes.forEach { knownIds = knownIds + it.id }
                    lastClearedAt = res.clearedAt
                    saveQueue.removeAt(0)
                    attempts = 0
                    status = if (saveQueue.isEmpty()) "Saved ✓" else "Saving…"
                } else {
                    attempts++
                    if (attempts < 3) {
                        // Usually just a clash with the other person's
                        // save — wait a beat and try the same stroke.
                        delay(300L * attempts)
                    } else {
                        saveQueue.removeAt(0)
                        pending.removeAll { it.id == stroke.id }
                        status = result.exceptionOrNull()?.message ?: "Could not save that stroke — check your connection and try again."
                        attempts = 0
                    }
                }
            }
            saving = false
        }
    }

    fun saveStroke(stroke: WhiteboardStroke) {
        saveQueue.add(stroke)
        processSaveQueue()
    }

    // Poll every 2 seconds, like the site's POLL_MS — skipped while
    // drawing, so a finger mid-stroke is never interrupted.
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000)
            if (drawing) continue
            repository.whiteboard()
                .onSuccess { res ->
                    if (res.clearedAt != null && res.clearedAt != lastClearedAt) {
                        lastClearedAt = res.clearedAt
                        strokes.clear()
                        knownIds = emptySet()
                        pending.clear()
                        if (res.clearedBy.isNotEmpty()) status = "Board cleared by ${res.clearedBy}."
                    }
                    val fresh = res.strokes
                    pending.removeAll { p -> fresh.any { it.id == p.id } }
                    val order = fresh.mapIndexed { i, s -> s.id to i }.toMap()
                    var added = false
                    for (s in fresh) {
                        if (s.id.isNotEmpty() && !knownIds.contains(s.id)) {
                            knownIds = knownIds + s.id
                            strokes.add(s)
                            added = true
                        }
                    }
                    if (added) {
                        val sorted = strokes.sortedBy { order[it.id] ?: Int.MAX_VALUE }
                        strokes.clear()
                        strokes.addAll(sorted)
                    }
                    lastClearedAt = res.clearedAt
                    if (status.startsWith("Saved") || status.startsWith("Loading") || status == "Synced") {
                        status = "Synced · ${strokes.size} strokes on the board"
                    }
                }
                .onFailure { status = "Could not reach the board — retrying…" }
        }
    }

    fun undo() {
        scope.launch {
            repository.undoWhiteboardStroke(user)
                .onSuccess { res ->
                    strokes.clear()
                    strokes.addAll(res.strokes)
                    knownIds = res.strokes.map { it.id }.toSet()
                    status = "Undid your last stroke."
                }
                .onFailure { status = it.message ?: "Nothing to undo" }
        }
    }

    fun clear() {
        scope.launch {
            repository.clearWhiteboard(user)
                .onSuccess { res ->
                    strokes.clear()
                    pending.clear()
                    saveQueue.clear()
                    knownIds = emptySet()
                    lastClearedAt = res.clearedAt
                    status = "Board cleared."
                }
                .onFailure { status = it.message ?: "Could not clear the board" }
        }
    }

    // The toolbar and the board, as local composables so the normal
    // layout and the fullscreen layout share the exact same controls
    // and canvas — one copy of the drawing code, not two.
    @Composable
    fun ColourSlider(
        value: Float,
        range: ClosedFloatingPointRange<Float>,
        track: Brush,
        onChange: (Float) -> Unit,
    ) {
        Box(Modifier.fillMaxWidth().height(48.dp)) {
            Box(
                Modifier.fillMaxSize()
                    .clip(RoundedCornerShape(999.dp))
                    .background(track),
            )
            Slider(
                value = value,
                onValueChange = onChange,
                valueRange = range,
                modifier = Modifier.fillMaxWidth(),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                ),
            )
        }
    }

    @Composable
    fun ToolbarContent() {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Colours: the six presets, plus a swatch showing the
            // colour in use (the site's <input type="color"> always
            // shows the current colour too).
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((hex, name) in WHITEBOARD_COLORS) {
                    Box(
                        Modifier.size(32.dp).clip(CircleShape)
                            .background(Color(android.graphics.Color.parseColor(hex)))
                            .border(
                                if (color == hex) 3.dp else 1.dp,
                                if (color == hex) SiteBlue else Color.White,
                                CircleShape,
                            )
                            .clickable { pickColor(hex) },
                    )
                }
                Box(
                    Modifier.size(32.dp).clip(CircleShape)
                        .background(Color(android.graphics.Color.parseColor(color)))
                        .border(2.dp, Color(0xFFC9A24B), CircleShape),
                )
            }
            // Free-form colour picker (the site's <input type="color">):
            // hue, saturation and value sliders. Moving any of them
            // picks that colour and switches to the pen.
            Text("🎨 Any colour: $color", color = SiteMuted, fontSize = 13.sp)
            ColourSlider(
                value = hue,
                range = 0f..360f,
                track = Brush.horizontalGradient(
                    listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red),
                ),
                onChange = { hue = it; applyCustomColor() },
            )
            ColourSlider(
                value = saturation,
                range = 0f..1f,
                track = Brush.horizontalGradient(
                    listOf(whiteboardHsvColor(hue, 0f, brightness), whiteboardHsvColor(hue, 1f, brightness)),
                ),
                onChange = { saturation = it; applyCustomColor() },
            )
            ColourSlider(
                value = brightness,
                range = 0f..1f,
                track = Brush.horizontalGradient(
                    listOf(Color.Black, whiteboardHsvColor(hue, saturation, 1f)),
                ),
                onChange = { brightness = it; applyCustomColor() },
            )
            // Sizes.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, value) in WHITEBOARD_SIZES) {
                    OutlinedButton(
                        onClick = { brushSize = value },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            label,
                            fontWeight = if (brushSize == value) FontWeight.Bold else FontWeight.Normal,
                            color = if (brushSize == value) SiteBlue else SiteNavyHeading,
                        )
                    }
                }
            }
            // Tools.
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in WHITEBOARD_TOOLS.chunked(3)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((id, label) in row) {
                            OutlinedButton(
                                onClick = { tool = id },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    label,
                                    fontSize = 13.sp,
                                    fontWeight = if (tool == id) FontWeight.Bold else FontWeight.Normal,
                                    color = if (tool == id) SiteBlue else SiteNavyHeading,
                                )
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { gridOn = !gridOn }, modifier = Modifier.weight(1f)) {
                    Text(if (gridOn) "▦ Squared paper: on" else "▦ Squared paper: off", fontSize = 13.sp)
                }
                OutlinedButton(onClick = { setFullscreen(!fullscreen) }, modifier = Modifier.weight(1f)) {
                    Text(if (fullscreen) "⛶ Shrink" else "⛶ Expand", fontSize = 13.sp)
                }
                OutlinedButton(onClick = { undo() }, modifier = Modifier.weight(1f)) {
                    Text("↩ Undo", fontSize = 13.sp)
                }
                OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.weight(1f)) {
                    Text("Clear", fontSize = 13.sp)
                }
            }
        }
    }

    @Composable
    fun BoardContent(modifier: Modifier) {
        Box(
            modifier
                .then(if (fullscreen) Modifier else Modifier.clip(RoundedCornerShape(16.dp)))
                .background(Color.White)
                .onSizeChanged { boardW = it.width.toFloat(); boardH = it.height.toFloat() }
                .pointerInput(tool, color, brushSize, boardW, boardH) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            if (boardW <= 0f || boardH <= 0f) return@detectDragGestures
                            drawing = true
                            val point = (offset.x / boardW).coerceIn(0f, 1f) to (offset.y / boardH).coerceIn(0f, 1f)
                            anchor = point
                            val stroke = WhiteboardStroke(
                                id = "local-" + UUID.randomUUID().toString(),
                                author = user,
                                color = color,
                                size = brushSize,
                                eraser = tool == "eraser",
                                points = listOf(listOf(point.first.toDouble(), point.second.toDouble())),
                            )
                            current = stroke
                            pending.add(stroke)
                        },
                        onDragEnd = {
                            drawing = false
                            anchor = null
                            val finished = current
                            current = null
                            if (finished != null) saveStroke(finished)
                        },
                        onDragCancel = {
                            drawing = false
                            anchor = null
                            current = null
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        val stroke = current ?: return@detectDragGestures
                        val point = ((change.position.x / boardW).coerceIn(0f, 1f) to (change.position.y / boardH).coerceIn(0f, 1f))
                        val updated = if (isWhiteboardShapeTool(tool) && anchor != null) {
                            val aspect = boardW / boardH.coerceAtLeast(1f)
                            val pts = whiteboardShapePoints(tool, anchor!!, point, aspect) ?: listOf(anchor!!)
                            stroke.copy(points = pts.map { listOf(it.first.toDouble(), it.second.toDouble()) })
                        } else {
                            stroke.copy(points = stroke.points + listOf(listOf(point.first.toDouble(), point.second.toDouble())))
                        }
                        current = updated
                        val idx = pending.indexOfFirst { it.id == stroke.id }
                        if (idx >= 0) pending[idx] = updated
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                // Squared paper, like the site's grid toggle.
                if (gridOn) {
                    val stepPx = with(density) { 32.dp.toPx() }
                    val gridColor = Color(0xFFBFD9E8)
                    var x = stepPx
                    while (x < size.width) {
                        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                        x += stepPx
                    }
                    var y = stepPx
                    while (y < size.height) {
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                        y += stepPx
                    }
                }
                // Eraser strokes need a layer of their own, so
                // BlendMode.Clear erases earlier strokes in this
                // canvas instead of the whole view.
                val layerRect = androidx.compose.ui.geometry.Rect(Offset.Zero, size)
                drawContext.canvas.saveLayer(layerRect, Paint())
                val all = strokes + pending
                for (stroke in all) {
                    drawWhiteboardStroke(stroke, size.width, size.height)
                }
                drawContext.canvas.restore()
            }
            if (strokes.isEmpty() && pending.isEmpty()) {
                Text(
                    "Draw here — your strokes appear on the other one's phone too.",
                    color = SiteMuted,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }
        }
    }

    if (fullscreen) {
        // True fullscreen, like the site's board-expanded: the board
        // takes the whole screen, the status floats at the top and the
        // toolbar sits at the bottom. The system bars and the app's
        // bottom nav are hidden; Back or Shrink brings them back.
        Column(Modifier.fillMaxSize().background(Color.White)) {
            Text(
                status,
                color = SiteNavyHeading,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            )
            BoardContent(Modifier.weight(1f).fillMaxWidth())
            Box(
                Modifier.fillMaxWidth().background(Color.White)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
            ) {
                ToolbarContent()
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text("Whiteboard", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
                Text("A shared board to draw on together — squared paper for maths.", color = SiteMuted, fontSize = 13.sp)
                Text(countsText(), color = SiteMuted, fontSize = 13.sp)
                Text(status, color = SiteNavyHeading, fontWeight = FontWeight.Bold)
            }
            item { ToolbarContent() }
            item {
                BoardContent(Modifier.fillMaxWidth().height(420.dp))
                Text(
                    "Strokes save one at a time, in the order drawn. The board refreshes every 2 seconds — the other person's strokes show up within a couple of seconds.",
                    color = SiteMuted, fontSize = 13.sp,
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear the board?") },
            text = { Text("Clear the whole board for both of you? This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    clear()
                }) { Text("Clear it", color = Color(0xFFB00020)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Keep it") }
            },
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWhiteboardStroke(
    stroke: WhiteboardStroke,
    boardW: Float,
    boardH: Float,
) {
    val pts = stroke.points
    if (pts.isEmpty()) return
    val widthPx = if (stroke.eraser) {
        maxOf(2f, stroke.size.toFloat() * boardW * 3f)
    } else {
        maxOf(1f, stroke.size.toFloat() * boardW)
    }
    if (pts.size == 1) {
        // A tap is a dot, not an invisible stroke.
        drawCircle(
            color = if (stroke.eraser) Color.Black else Color(android.graphics.Color.parseColor(stroke.color)),
            radius = widthPx / 2,
            center = Offset(pts[0][0].toFloat() * boardW, pts[0][1].toFloat() * boardH),
            blendMode = if (stroke.eraser) BlendMode.Clear else BlendMode.SrcOver,
        )
        return
    }
    val path = androidx.compose.ui.graphics.Path()
    path.moveTo(pts[0][0].toFloat() * boardW, pts[0][1].toFloat() * boardH)
    for (i in 1 until pts.size) {
        path.lineTo(pts[i][0].toFloat() * boardW, pts[i][1].toFloat() * boardH)
    }
    drawPath(
        path = path,
        color = if (stroke.eraser) Color.Black else Color(android.graphics.Color.parseColor(stroke.color)),
        style = Stroke(width = widthPx, cap = StrokeCap.Round),
        blendMode = if (stroke.eraser) BlendMode.Clear else BlendMode.SrcOver,
    )
}
