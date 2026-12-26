package fr.agentdeck.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import fr.agentdeck.shared.AgentState

private const val TEXT_SCALE = 4f
private const val DETAIL_ZOOM = 1.5f

private class DeckColors(dark: Boolean) {
    val text = if (dark) Color(0xFFF3F1EC) else Color(0xFF111111)
    val faint = if (dark) Color(0xFFA8A6A1) else Color(0xFF5F5F5F)
    val line = if (dark) Color(0xFF4A4A48) else Color(0xFFCFCFCF)
    val blocks = if (dark) listOf(Color(0xFF1C1C1B), Color(0xFF282827)) else listOf(Color(0xFFF4F4F4), Color(0xFFE7E7E7))
    val seen = if (dark) Color(0xFF353533) else Color.White

    fun fill(s: AgentState) = when (s) {
        AgentState.WORKING -> Color(0xFF1F5FD0)
        AgentState.WAITING -> Color(0xFFFFD91A)
        AgentState.DONE -> Color(0xFF14804A)
        AgentState.FAILED -> Color(0xFFC4312F)
        AgentState.SEEN -> seen
    }

    fun on(s: AgentState) = when (s) {
        AgentState.WAITING -> Color(0xFF111111)
        AgentState.SEEN -> faint
        else -> Color.White
    }
}

fun AgentState.label() = when (this) {
    AgentState.WORKING -> "working"
    AgentState.WAITING -> "needs you"
    AgentState.DONE -> "done"
    AgentState.FAILED -> "stopped"
    AgentState.SEEN -> "seen"
}

@Composable
fun DeckMap(
    layout: DeckLayout, camera: Camera, now: () -> Long,
    onTile: (TileBox) -> Unit, onFolder: (FolderBox) -> Unit, modifier: Modifier = Modifier,
) {
    val colors = DeckColors(isSystemInDarkTheme())
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val current by rememberUpdatedState(layout)
    val tileClick by rememberUpdatedState(onTile)
    val folderClick by rememberUpdatedState(onFolder)
    val size = remember { mutableStateOf(Size.Zero) }
    LaunchedEffect(size.value, layout.height) { camera.resize(size.value, layout.height) }

    val working = layout.tiles.any { it.agent?.state == AgentState.WORKING }
    val pulse = if (working) rememberInfiniteTransition(label = "working").animateFloat(
        1f, 0f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse), label = "ring",
    ) else remember { mutableFloatStateOf(0f) }

    Canvas(
        modifier.clipToBounds()
            .onSizeChanged { size.value = Size(it.width.toFloat(), it.height.toFloat()) }
            .semantics {
                contentDescription = "Agent map"
                customActions = layout.tiles.map { t ->
                    val label = t.agent?.let { "${it.title}, ${it.state.label()}" } ?: "New chat in ${t.folder.ifEmpty { "root" }}"
                    CustomAccessibilityAction(label) { onTile(t); true }
                }
            }
            .pointerInput(camera) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    camera.stop()
                    val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                    var travelled = Offset.Zero
                    var moved = false
                    var pinched = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed == 0) break
                        if (pressed > 1) pinched = true
                        val pan = event.calculatePan()
                        travelled += pan
                        if (!moved && (pinched || travelled.getDistance() > viewConfiguration.touchSlop)) moved = true
                        if (moved) {
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (centroid != Offset.Unspecified) camera.transform(centroid, pan, event.calculateZoom())
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                        if (!pinched) event.changes.first().let { tracker.addPosition(it.uptimeMillis, it.position) }
                    }
                    if (!moved) {
                        val p = camera.toWorld(down.position)
                        val tile = current.tileAt(p)
                        if (tile != null) tileClick(tile) else current.folderAt(p)?.let(folderClick)
                    } else if (!pinched) {
                        tracker.calculateVelocity().let { camera.fling(Offset(it.x, it.y)) }
                    }
                }
            },
    ) {
        val scale = camera.scale
        if (scale == 0f) return@Canvas
        val time = now()
        val detailed = camera.zoom >= DETAIL_ZOOM
        val visible = Rect(camera.toWorld(Offset.Zero), camera.toWorld(Offset(this.size.width, this.size.height)))
        withTransform({
            translate(camera.offset.x, camera.offset.y)
            scale(scale, scale, Offset.Zero)
        }) {
            layout.folders.forEach { f ->
                if (!f.rect.overlaps(visible)) return@forEach
                drawRoundRect(colors.blocks[f.depth.coerceAtMost(1)], f.rect.topLeft, f.rect.size, CornerRadius(10f))
                text(measurer, f.name, 12f, colors.text, f.rect.left + 8f, f.rect.top + 5f, f.rect.width - 16f, bold = true)
            }
            layout.tiles.forEach { t ->
                if (t.rect.overlaps(visible)) tile(t, colors, measurer, time, detailed) { pulse.value }
            }
        }
    }
}

private fun DrawScope.tile(t: TileBox, colors: DeckColors, m: TextMeasurer, now: Long, detailed: Boolean, pulse: () -> Float) {
    val r = t.rect
    val corner = CornerRadius(8f)
    val a = t.agent
    if (a == null) {
        drawRoundRect(colors.line, r.topLeft, r.size, corner, Stroke(1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f))))
        drawLine(colors.faint, r.center - Offset(6f, 0f), r.center + Offset(6f, 0f), 1.5f)
        drawLine(colors.faint, r.center - Offset(0f, 6f), r.center + Offset(0f, 6f), 1.5f)
        return
    }
    val on = colors.on(a.state)
    drawRoundRect(colors.fill(a.state), r.topLeft, r.size, corner)
    if (a.state == AgentState.SEEN) drawRoundRect(colors.line, r.topLeft, r.size, corner, Stroke(1f))
    if (a.state == AgentState.WORKING) {
        drawRoundRect(Color.White.copy(alpha = 0.75f * pulse()), r.topLeft + Offset(1f, 1f), Size(TILE - 2f, TILE - 2f), CornerRadius(7f), Stroke(2f))
    }
    val elapsed = a.elapsedMs(now)
    if (detailed) {
        val inner = TILE - 8f
        text(m, a.title, 7f, on, r.left + 4f, r.top + 3.5f, inner, lines = 2, bold = true)
        text(m, a.state.label(), 5.5f, on, r.left + 4f, r.bottom - 18.5f, inner)
        text(m, if (a.state == AgentState.WORKING) formatLong(elapsed) else formatShort(elapsed), 8f, on, r.left + 4f, r.bottom - 12.5f, inner, bold = true)
    } else {
        text(m, formatShort(elapsed), 14f, on, r.left, r.center.y - 9f, TILE, bold = true, centered = true)
    }
}

private val unitDensity = Density(1f)

private fun DrawScope.text(
    m: TextMeasurer, value: String, size: Float, color: Color, x: Float, y: Float, width: Float,
    lines: Int = 1, bold: Boolean = false, centered: Boolean = false,
) {
    val result: TextLayoutResult = m.measure(
        value,
        TextStyle(fontSize = (size * TEXT_SCALE).sp, lineHeight = (size * TEXT_SCALE * 1.2f).sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal),
        overflow = TextOverflow.Ellipsis, maxLines = lines,
        constraints = Constraints(maxWidth = (width * TEXT_SCALE).toInt().coerceAtLeast(1)),
        density = unitDensity,
    )
    val left = if (centered) x + (width - result.size.width / TEXT_SCALE) / 2 else x
    withTransform({
        translate(left, y)
        scale(1 / TEXT_SCALE, 1 / TEXT_SCALE, Offset.Zero)
    }) { drawText(result, color) }
}
