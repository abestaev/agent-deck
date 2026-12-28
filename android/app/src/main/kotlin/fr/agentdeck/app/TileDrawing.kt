package fr.agentdeck.app

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import fr.agentdeck.shared.AgentState

private const val INSET = 2f
private const val RADIUS = 9f

val AgentState.callsUser get() = this == AgentState.DONE || this == AgentState.WAITING

private class TileMetrics(size: Size, clockLength: Int) {
    val narrow = size.width < 92f
    val short = size.height < 88f
    val padding = if (narrow) 8f else 11f
    val top = if (size.height < 100f) 7f else 10f
    val titleSize = if (narrow) 13f else (size.maxDimension * 0.062f).coerceIn(14f, 25f)
    val titleLines = if (size.height < 100f) 1 else 2
    val clockSize = minOf(size.width * 0.2f, size.height * 0.3f).coerceIn(17f, 78f)
        .coerceAtMost((size.width - 2 * padding) / (clockLength * 0.56f))
    val stateSize = (size.maxDimension * 0.04f).coerceIn(13f, 17f)
    val showGlyph = !(short && size.width < 104f)
    val showState = !short && !narrow
    val glyphSize = if (narrow) 18f else 15f

    fun glyphTopLeft(width: Float, height: Float) =
        if (short) Offset(width - padding - glyphSize, height - top - glyphSize - 1f)
        else Offset(padding, height - top - clockSize - 6f - (glyphSize + if (showState) stateSize * 1.2f else glyphSize) / 2f)
}

private inline fun DrawScope.inTile(moving: MovingPiece, progress: Float, block: DrawScope.(width: Float, height: Float, target: Size) -> Unit) {
    val rect = moving.rect(progress).deflate(INSET)
    if (rect.width <= 1f || rect.height <= 1f) return
    val target = Size(moving.piece.rect.width - 2 * INSET, moving.piece.rect.height - 2 * INSET)
    if (target.width <= 1f || target.height <= 1f) return
    val scale = minOf(rect.width / target.width, rect.height / target.height)
    val dp = density
    withTransform({
        scale(dp, dp, Offset.Zero)
        translate(rect.left, rect.top)
        scale(scale, scale, Offset.Zero)
    }) { block(rect.width / scale, rect.height / scale, target) }
}

fun DrawScope.drawPiece(moving: MovingPiece, progress: Float, measurer: TextMeasurer, now: Long) {
    val alpha = moving.alpha(progress).coerceIn(0f, 1f)
    if (alpha == 0f) return
    inTile(moving, progress) { width, height, target ->
        when (val piece = moving.piece) {
            is LabelPiece -> {
                val size = if (piece.group) 17f else 14f
                val color = if (piece.group) Ink.text else Ink.soft
                val name = text(
                    measurer, piece.name, size, color, alpha, if (piece.group) FontWeight.SemiBold else FontWeight.Medium,
                    Offset(2f, (height - size * 1.2f) / 2), target.width - if (piece.group) 22f else 6f,
                )
                if (piece.group) chevron(Offset(name + 11f, height / 2), Ink.soft.copy(alpha = alpha * 0.7f))
            }
            is EmptyPiece -> {
                drawRoundRect(Ink.panel, size = Size(width, height), cornerRadius = CornerRadius(RADIUS), alpha = alpha * 0.7f)
                val roomy = target.height >= 58f
                text(
                    measurer, piece.name, 14f, Ink.soft, alpha, FontWeight.Medium,
                    Offset(10f, if (roomy) 8f else (height - 17f) / 2), target.width - if (roomy) 18f else 38f,
                )
                val center = Offset(width - 18f, if (roomy) height - 18f else height / 2)
                if (piece.group) chevron(center, Ink.soft.copy(alpha = alpha)) else plus(center, Ink.soft.copy(alpha = alpha))
            }
            is AgentPiece -> agentTile(piece, width, height, target, alpha, measurer, now)
        }
    }
}

private fun DrawScope.agentTile(piece: AgentPiece, width: Float, height: Float, target: Size, alpha: Float, measurer: TextMeasurer, now: Long) {
    val agent = piece.agent
    val colors = agent.state.colors
    val clock = agent.clock(now)
    val m = TileMetrics(target, clock.length)
    drawRoundRect(colors.fill, size = Size(width, height), cornerRadius = CornerRadius(RADIUS), alpha = alpha)
    clipRect(0f, 0f, width, height) {
        val room = target.width - 2 * m.padding
        text(measurer, agent.title, m.titleSize, colors.text, alpha, FontWeight.Medium, Offset(m.padding, m.top), room, m.titleLines, -0.01f)
        text(
            measurer, clock, m.clockSize, colors.text, alpha, FontWeight.Medium,
            Offset(m.padding, height - m.top - m.clockSize * 1.1f), room, 1, -0.04f, tabular = true,
        )
        if (!m.showGlyph) return@clipRect
        val at = m.glyphTopLeft(width, height)
        if (agent.state != AgentState.WORKING) glyph(agent.state, at, m.glyphSize, colors.accent.copy(alpha = alpha))
        if (m.showState) text(
            measurer, agent.state.label, m.stateSize, colors.text, alpha * 0.88f, FontWeight.Medium,
            Offset(at.x + m.glyphSize + 5f, at.y + (m.glyphSize - m.stateSize * 1.2f) / 2), room - m.glyphSize - 5f,
        )
    }
}

fun DrawScope.drawSignal(moving: MovingPiece, progress: Float, spin: Float, glow: Float, now: Long) {
    val agent = (moving.piece as? AgentPiece)?.agent ?: return
    val alpha = moving.alpha(progress).coerceIn(0f, 1f)
    if (alpha == 0f || agent.state != AgentState.WORKING && !agent.state.callsUser) return
    inTile(moving, progress) { width, height, target ->
        val colors = agent.state.colors
        if (agent.state.callsUser) {
            drawRoundRect(
                colors.accent, Offset(1.25f, 1.25f), Size(width - 2.5f, height - 2.5f),
                CornerRadius(RADIUS - 1.25f), Stroke(2.5f), alpha = alpha * glow,
            )
            return@inTile
        }
        val m = TileMetrics(target, agent.clock(now).length)
        if (!m.showGlyph) return@inTile
        val at = m.glyphTopLeft(width, height)
        val ring = m.glyphSize * 0.76f
        val margin = (m.glyphSize - ring) / 2
        drawArc(
            colors.accent, spin, 270f, false, at + Offset(margin, margin), Size(ring, ring),
            alpha = alpha, style = Stroke(m.glyphSize / 10f, cap = StrokeCap.Round),
        )
    }
}

private val unitDensity = Density(1f)

private fun DrawScope.text(
    measurer: TextMeasurer, value: String, size: Float, color: Color, alpha: Float, weight: FontWeight,
    at: Offset, width: Float, lines: Int = 1, spacing: Float = 0f, tabular: Boolean = false,
): Float {
    if (width < 1f) return 0f
    val rendered = size * density
    val result: TextLayoutResult = measurer.measure(
        value,
        TextStyle(
            fontFamily = Geist, fontSize = rendered.sp, lineHeight = (rendered * 1.18f).sp, fontWeight = weight,
            letterSpacing = spacing.em, fontFeatureSettings = if (tabular) "tnum" else null,
        ),
        overflow = TextOverflow.Ellipsis, maxLines = lines,
        constraints = Constraints(maxWidth = (width * density).toInt().coerceAtLeast(1)),
        density = unitDensity,
    )
    val px = 1 / density
    withTransform({
        translate(at.x, at.y)
        scale(px, px, Offset.Zero)
    }) { drawText(result, color, alpha = alpha) }
    return result.size.width / density
}

private val checkMark = Path().apply { moveTo(4f, 12.5f); lineTo(9.5f, 18f); lineTo(20f, 6.5f) }
private val questionMark = Path().apply {
    moveTo(8f, 8.5f)
    cubicTo(8f, 3.2f, 16f, 3.2f, 16f, 8.4f)
    cubicTo(16f, 11.6f, 12f, 11.8f, 12f, 15f)
}
private val exclamationMark = Path().apply { moveTo(12f, 4f); lineTo(12f, 14f) }

private fun DrawScope.glyph(state: AgentState, at: Offset, size: Float, color: Color) {
    withTransform({
        translate(at.x, at.y)
        scale(size / 24f, size / 24f, Offset.Zero)
    }) {
        val path = when (state) {
            AgentState.WAITING -> questionMark
            AgentState.FAILED -> exclamationMark
            else -> checkMark
        }
        drawPath(path, color, style = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (path !== checkMark) drawCircle(color, 1.7f, Offset(12f, 19.8f))
    }
}

private fun DrawScope.chevron(center: Offset, color: Color) {
    drawLine(color, center + Offset(-2f, -4f), center + Offset(2f, 0f), 1.4f, StrokeCap.Round)
    drawLine(color, center + Offset(2f, 0f), center + Offset(-2f, 4f), 1.4f, StrokeCap.Round)
}

private fun DrawScope.plus(center: Offset, color: Color) {
    drawLine(color, center - Offset(6f, 0f), center + Offset(6f, 0f), 1.6f, StrokeCap.Round)
    drawLine(color, center - Offset(0f, 6f), center + Offset(0f, 6f), 1.6f, StrokeCap.Round)
}
