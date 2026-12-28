package fr.agentdeck.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.util.lerp

private val easing = CubicBezierEasing(0.3f, 0.9f, 0.25f, 1f)

class MovingPiece(val piece: Piece, val from: Rect, val to: Rect, val alphaFrom: Float, val alphaTo: Float) {
    fun rect(progress: Float) = lerp(from, to, progress)
    fun alpha(progress: Float) = lerp(alphaFrom, alphaTo, progress)
}

class MosaicMotion {
    var pieces by mutableStateOf(emptyList<MovingPiece>())
        private set
    var mosaic by mutableStateOf<Mosaic?>(null)
        private set
    private val animation = Animatable(1f)
    val progress: Float get() = animation.value

    suspend fun show(next: Mosaic, scroll: Float) {
        val previous = mosaic
        if (previous == null || previous.size.width != next.size.width) {
            pieces = next.pieces.map { MovingPiece(it, it.rect, it.rect, 1f, 1f) }
            mosaic = next
            animation.snapTo(1f)
            return
        }
        val moved = previous.path != next.path
        val shift = Offset(0f, if (moved) -scroll else 0f)
        val zoom = if (moved) zoomBetween(previous, next, shift) else null
        val before = pieces.filter { it.alphaTo > 0f }.associate { it.piece.key to (it.rect(progress).translate(shift) to it.alpha(progress)) }
        val arriving = next.pieces.map { piece ->
            val old = before[piece.key]
            MovingPiece(piece, old?.first ?: zoom?.invoke(piece.rect) ?: piece.rect, piece.rect, old?.second ?: 0f, 1f)
        }
        val kept = next.pieces.mapTo(HashSet()) { it.key }
        val leaving = pieces.filter { it.alphaTo > 0f && it.piece.key !in kept }.map {
            val (rect, alpha) = before.getValue(it.piece.key)
            MovingPiece(it.piece, rect, zoom?.invoke(rect) ?: rect, alpha, 0f)
        }
        animation.snapTo(0f)
        pieces = leaving + arriving
        mosaic = next
        animation.animateTo(1f, tween(380, easing = easing))
        pieces = arriving
    }

    private fun zoomBetween(previous: Mosaic, next: Mosaic, shift: Offset): ((Rect) -> Rect)? {
        val entered = previous.regions[next.path]?.translate(shift)
        if (entered != null) return rescale(entered, Rect(Offset.Zero, next.size))
        return next.regions[previous.path]?.let { rescale(it, Rect(Offset.Zero, previous.size)) }
    }

    private fun rescale(from: Rect, to: Rect): (Rect) -> Rect = { r ->
        val x = to.width / from.width
        val y = to.height / from.height
        Rect(
            Offset(to.left + (r.left - from.left) * x, to.top + (r.top - from.top) * y),
            Size(r.width * x, r.height * y),
        )
    }
}
