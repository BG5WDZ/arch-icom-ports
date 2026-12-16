// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import uk.hamdigital.icom.IcomScopeAssembler
import uk.hamdigital.rig.IcomNet
import kotlin.math.roundToInt

private const val WATERFALL_ROWS = 160
private const val AMPLITUDE_MAX = 160f

@Composable
private fun ScopeChip(label: String, onClick: (() -> Unit)?) {
    Surface(
        shape = ArchPillShape,
        color = Color.White.copy(alpha = if (onClick != null) 0.07f else 0.035f),
        modifier = if (onClick != null) Modifier.clickable { onClick() } else Modifier,
    ) { uk.hamdigital.ui.Text(label, color = if (onClick != null) Pal.Text2 else Pal.Dim, fontSize = 10.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
}

@Composable
private fun ScopePill(label: String, onClick: (() -> Unit)?, highlighted: Boolean = false, accent: Boolean = false) {
    Surface(
        shape = ArchPillShape,
        color = when {
            highlighted -> Pal.Amber.copy(alpha = 0.18f)
            accent -> Pal.Accent.copy(alpha = 0.16f)
            else -> Color.White.copy(alpha = if (onClick != null) 0.07f else 0.035f)
        },
        modifier = if (onClick != null) Modifier.clickable { onClick() } else Modifier,
    ) {
        uk.hamdigital.ui.Text(
            label,
            color = when {
                highlighted -> Pal.Amber
                accent -> Pal.Cyan
                else -> if (onClick != null) Pal.Text2 else Pal.Dim
            },
            fontSize = 10.sp,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ScopeMetricChip(label: String, onClick: (() -> Unit)?) {
    Surface(
        shape = ArchPillShape,
        color = Color.White.copy(alpha = if (onClick != null) 0.07f else 0.035f),
        modifier = if (onClick != null) Modifier.clickable { onClick() } else Modifier,
    ) {
        uk.hamdigital.ui.Text(
            label,
            color = if (onClick != null) Pal.Text2 else Pal.Dim,
            fontSize = 10.sp,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ScopeHeader(
    spanText: String,
    speedText: String,
    refreshFps: Int,
    fps: Int,
    tuneLocked: Boolean,
    lockText: String?,
    rfGainText: String?,
    powerText: String?,
    squelchText: String?,
    onRfGainClick: (() -> Unit)?,
    onPowerClick: (() -> Unit)?,
    onSquelchClick: (() -> Unit)?,
    onSpanClick: (() -> Unit)?,
    onSpeedClick: (() -> Unit)?,
    onRefreshClick: (() -> Unit)?,
    onLockClick: (() -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScopePill(spanText, onSpanClick, accent = true)
        if (speedText.isNotBlank()) ScopePill(speedText, onSpeedClick)
        ScopePill(lockText ?: if (tuneLocked) "已锁" else "锁", onLockClick, highlighted = tuneLocked)
        if (rfGainText != null) ScopeMetricChip("RF $rfGainText", onRfGainClick)
        if (powerText != null) ScopeMetricChip("PWR $powerText", onPowerClick)
        if (squelchText != null) ScopeMetricChip("SQL $squelchText", onSquelchClick)
        Spacer(Modifier.weight(1f))
        uk.hamdigital.ui.Text("$fps FPS", color = Pal.Muted, fontSize = 10.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, maxLines = 1, softWrap = false)
        ScopePill("刷新 $refreshFps", onRefreshClick)
    }
}

@Composable
fun IcomScopePanel(
    modifier: Modifier = Modifier,
    showHeader: Boolean = true,
    spanText: String = "±25 kHz",
    speedText: String = "",
    refreshFps: Int = 30,
    palette: ScopePalette = ScopePalette.CLASSIC,
    peakHold: Boolean = true,
    smoothing: Int = 2,
    enabled: Boolean = true,
    tuneLocked: Boolean = false,
    lockText: String? = null,
    onLockClick: (() -> Unit)? = null,
    rfGainText: String? = null,
    powerText: String? = null,
    squelchText: String? = null,
    onRfGainClick: (() -> Unit)? = null,
    onPowerClick: (() -> Unit)? = null,
    onSquelchClick: (() -> Unit)? = null,
    onSpanClick: (() -> Unit)? = null,
    onSpeedClick: (() -> Unit)? = null,
    onRefreshClick: (() -> Unit)? = null,
    onFrequencyPreview: ((Long) -> Unit)? = null,
    onFrequencyDragChange: ((Boolean) -> Unit)? = null,
    onFrequencyTap: ((Long) -> Unit)? = null,
) {
    val style = remember(palette) { SpectrumStyle.of(palette) }
    val textMeasurer = rememberTextMeasurer()
    val axisLabelStyle = TextStyle(color = Color.White.copy(alpha = 0.45f), fontSize = 8.sp, fontFamily = FontFamily.Monospace)
    var frame by remember { mutableStateOf<IcomScopeAssembler.Frame?>(null) }
    val pixels = remember { IntArray(475 * WATERFALL_ROWS) { style.waterfallLut[0] } }
    val buffers = remember { Array(2) { WaterfallImage(475, WATERFALL_ROWS) } }
    var bufferSlot by remember { mutableIntStateOf(0) }
    var image by remember { mutableStateOf<WaterfallImage?>(null) }
    var frameCount by remember { mutableIntStateOf(0) }
    var fps by remember { mutableIntStateOf(0) }
    var trace by remember { mutableStateOf<IntArray?>(null) }
    var peak by remember { mutableStateOf<IntArray?>(null) }
    // Palette changed: recolour the stored rows and drop the traces so nothing keeps the old colours.
    LaunchedEffect(style) {
        pixels.fill(style.waterfallLut[0])
        buffers.forEach { it.setPixels(pixels, 0, 475, 0, 0, 475, WATERFALL_ROWS) }
        image = null; trace = null; peak = null
    }
    LaunchedEffect(refreshFps, smoothing, peakHold, style) {
        var lastFrameMs = 0L
        val minFrameMs = (1000L / refreshFps.coerceIn(1, 60)).coerceAtLeast(16L)
        var smoothed: IntArray? = null
        IcomNet.scope.collect { f ->
            if (f == null) {
                frame = null
                image = null
                trace = null
                peak = null
                smoothed = null
                frameCount = 0
                lastFrameMs = 0L
                return@collect
            }
            val now = System.currentTimeMillis()
            if (now - lastFrameMs < minFrameMs) return@collect
            lastFrameMs = now
            frameCount++
            val current = smoothAmplitudes(f.amplitudes, smoothed, smoothing)
            smoothed = current
            trace = current
            peak = if (peakHold) updatePeak(current, peak, decay = 2) else null
            val width = f.amplitudes.size.coerceAtMost(475)
            var updated: WaterfallImage? = null
            if (width > 0) {
                val slot = bufferSlot
                updated = withContext(Dispatchers.Default) {
                    System.arraycopy(pixels, 0, pixels, width, pixels.size - width)
                    for (x in 0 until width) {
                        pixels[x] = style.waterfallLut[style.amplitudeLut[f.amplitudes[x].coerceIn(0, 160)]]
                    }
                    buffers[slot].setPixels(pixels, 0, 475, 0, 0, 475, WATERFALL_ROWS)
                    buffers[slot]
                }
                bufferSlot = 1 - slot
            }
            frame = f
            updated?.let { image = it }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            fps = frameCount
            frameCount = 0
        }
    }
    val f = frame
    val displayFrame by rememberUpdatedState(frame)
    val latestPreview by rememberUpdatedState(onFrequencyPreview)
    val latestTap by rememberUpdatedState(onFrequencyTap)
    val latestDragChange by rememberUpdatedState(onFrequencyDragChange)
    var cursorHz by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(enabled, tuneLocked) {
        if (!enabled || tuneLocked) {
            cursorHz = null
            latestDragChange?.invoke(false)
        }
    }
    fun frequencyAt(x: Float, width: Float): Long? {
        val scope = displayFrame ?: return null
        if (width <= 0f || scope.endMhz <= scope.startMhz) return null
        val mhz = scope.startMhz + (scope.endMhz - scope.startMhz) * (x / width).coerceIn(0f, 1f)
        val hz = (mhz * 1_000_000.0).toLong()
        return hz.takeIf { it in 30_000L..1_300_000_000L }
    }
    fun markerX(width: Float): Float? {
        val hz = cursorHz ?: return null
        val scope = f ?: return null
        if (width <= 0f || scope.endMhz <= scope.startMhz) return null
        val mhz = hz / 1_000_000.0
        if (mhz !in scope.startMhz..scope.endMhz) return null
        return ((mhz - scope.startMhz) / (scope.endMhz - scope.startMhz) * width).toFloat()
    }
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFF070A10))
            .border(1.dp, Pal.Separator, RoundedCornerShape(20.dp)),
    ) {
        if (showHeader) ScopeHeader(
            spanText = spanText,
            speedText = speedText,
            refreshFps = refreshFps,
            fps = fps,
            tuneLocked = tuneLocked,
            lockText = lockText,
            rfGainText = rfGainText,
            powerText = powerText,
            squelchText = squelchText,
            onRfGainClick = onRfGainClick,
            onPowerClick = onPowerClick,
            onSquelchClick = onSquelchClick,
            onSpanClick = onSpanClick,
            onSpeedClick = onSpeedClick,
            onRefreshClick = onRefreshClick,
            onLockClick = onLockClick,
        )
        if (showHeader) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
        Box(
            Modifier.fillMaxWidth().weight(1f).then(
                if (enabled && !tuneLocked && latestTap != null) Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        var selectedHz: Long? = null
                        var completed = false
                        fun moveTo(x: Float) {
                            val clamped = x.coerceIn(0f, size.width.toFloat())
                            val hz = frequencyAt(clamped, size.width.toFloat()) ?: return
                            if (hz == selectedHz) return
                            selectedHz = hz
                            cursorHz = hz
                            latestPreview?.invoke(hz)
                        }
                        latestDragChange?.invoke(true)
                        moveTo(down.position.x)
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                moveTo(change.position.x)
                                change.consume()
                                if (!change.pressed) {
                                    completed = true
                                    break
                                }
                            }
                        } finally {
                            if (completed) selectedHz?.let { latestTap?.invoke(it) }
                            else cursorHz = null
                            latestDragChange?.invoke(false)
                        }
                    }
                } else Modifier,
            ),
        ) {
            Column(Modifier.fillMaxSize()) {
                Canvas(Modifier.fillMaxWidth().weight(1.35f)) {
                    drawRect(Color(0xFF04060B))
                    val axisH = 13.dp.toPx()
                    val plotH = (size.height - axisH).coerceAtLeast(1f)
                    // Relative-dB grid (Icom amplitudes are not calibrated dBm, so the scale is relative).
                    listOf(0, -20, -40, -60).forEach { db ->
                        val amp = amplitudeForDb(db.toFloat())
                        val y = plotH - (amp / AMPLITUDE_MAX) * plotH * 0.92f
                        drawLine(Color.White.copy(alpha = 0.075f), Offset(0f, y), Offset(size.width, y), 1f)
                        val text = if (db == 0) "0" else "$db"
                        val layout = textMeasurer.measure(text, axisLabelStyle)
                        val ty = if (db == 0) 1f else y - layout.size.height - 1f
                        val tx = size.width - layout.size.width - 4f
                        drawRect(Color(0x99040710), Offset(tx - 2f, ty - 1f), Size(layout.size.width + 4f, layout.size.height + 2f))
                        drawText(layout, topLeft = Offset(tx, ty))
                    }
                    // Frequency grid: 5 divisions with aligned MHz labels at the bottom of the spectrum.
                    val scope = f
                    for (i in 0..4) {
                        val x = size.width * i / 4f
                        drawLine(Color.White.copy(alpha = 0.06f), Offset(x, 0f), Offset(x, plotH), 1f)
                        val mhz = scope?.let { it.startMhz + (it.endMhz - it.startMhz) * i / 4.0 }
                        if (mhz != null) {
                            drawLine(Color.White.copy(alpha = 0.25f), Offset(x, plotH - 4f), Offset(x, plotH), 1f)
                            val label = "%.4f".format(java.util.Locale.ROOT, mhz)
                            val layout = textMeasurer.measure(label, axisLabelStyle)
                            val tx = (x - layout.size.width / 2f).coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
                            drawText(layout, topLeft = Offset(tx, plotH + 1f))
                        }
                    }
                    val t = trace
                    if (t != null && t.size >= 2) {
                        val last = t.size - 1
                        fun xAt(i: Int) = i.toFloat() / last * size.width
                        fun yAt(i: Int) = plotH - (t[i].coerceIn(0, 160) / AMPLITUDE_MAX) * plotH * 0.92f
                        // Peak-hold trace (thin, slowly decaying) behind the live trace.
                        peak?.takeIf { peakHold && it.size == t.size }?.let { p ->
                            val path = Path()
                            for (i in p.indices) {
                                val x = xAt(i)
                                val y = plotH - (p[i].coerceIn(0, 160) / AMPLITUDE_MAX) * plotH * 0.92f
                                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(path, Color.White.copy(alpha = 0.30f), style = Stroke(width = 1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        // Gradient fill from the trace down to the baseline (SDR++ / SDR# look).
                        val fill = Path()
                        fill.moveTo(0f, plotH)
                        for (i in t.indices) fill.lineTo(xAt(i), yAt(i))
                        fill.lineTo(size.width, plotH)
                        fill.close()
                        drawPath(fill, Brush.verticalGradient(listOf(style.fillTop, style.fillMid, Color.Transparent)), style = Fill)
                        // Glow + bright main trace.
                        val path = Path()
                        for (i in t.indices) {
                            val x = xAt(i)
                            val y = yAt(i)
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, style.traceColor.copy(alpha = 0.16f), style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        drawPath(path, style.traceColor, style = Stroke(width = 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    // Cursor: line + frequency chip.
                    // Center frequency marker (subtle dashed line).
                    var centerY = 0f
                    while (centerY < plotH) {
                        drawLine(Color.White.copy(alpha = 0.10f), Offset(size.width / 2f, centerY), Offset(size.width / 2f, minOf(centerY + 3f, plotH)), 1f)
                        centerY += 7f
                    }
                    markerX(size.width)?.let { x ->
                        drawLine(Color(0x3330D158), Offset(x, 0f), Offset(x, plotH), 7f)
                        drawLine(Color(0xFF30D158), Offset(x, 0f), Offset(x, plotH), 2f)
                        drawCircle(Color(0xFF30D158), 4.5f, Offset(x, 5f))
                        val hz = cursorHz
                        if (hz != null) {
                            val label = "%.4f MHz".format(java.util.Locale.ROOT, hz / 1_000_000.0)
                            val layout = textMeasurer.measure(label, TextStyle(color = Color.White, fontSize = 9.sp, fontFamily = FontFamily.Monospace))
                            val tx = (x + 6f).coerceAtMost((size.width - layout.size.width - 8f).coerceAtLeast(0f))
                            drawRect(Color(0xCC101820), Offset(tx - 4f, 3f), Size(layout.size.width + 8f, layout.size.height + 4f))
                            drawText(layout, topLeft = Offset(tx, 5f))
                        }
                    }
                }
                Canvas(Modifier.fillMaxWidth().weight(1.0f)) {
                    drawRect(Color(0xFF02040A))
                    image?.let { bmp ->
                        drawImage(bmp.imageBitmap, IntOffset.Zero, IntSize(475, WATERFALL_ROWS),
                            dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low)
                    }
                    // Grid aligned with the spectrum above.
                    for (i in 0..4) {
                        val x = size.width * i / 4f
                        drawLine(Color.White.copy(alpha = 0.10f), Offset(x, 0f), Offset(x, size.height), 1f)
                    }
                    for (i in 1..5) {
                        val y = size.height * i / 6f
                        drawLine(Color.White.copy(alpha = 0.05f), Offset(0f, y), Offset(size.width, y), 1f)
                    }
                    // Center frequency: dashed line.
                    var y = 0f
                    while (y < size.height) {
                        drawLine(Color.White.copy(alpha = 0.22f), Offset(size.width / 2f, y), Offset(size.width / 2f, minOf(y + 3f, size.height)), 1f)
                        y += 7f
                    }
                    markerX(size.width)?.let { x ->
                        drawLine(Color(0x3330D158), Offset(x, 0f), Offset(x, size.height), 7f)
                        drawLine(Color(0xFF30D158), Offset(x, 0f), Offset(x, size.height), 2f)
                    }
                }
            }
        }
    }
}
