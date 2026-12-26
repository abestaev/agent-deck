package fr.agentdeck.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val MAX_ZOOM = 5f

class Camera(private val scope: CoroutineScope) {
    var zoom by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    var viewport by mutableStateOf(Size.Zero)
        private set
    var worldHeight by mutableFloatStateOf(0f)
        private set
    private var motion: Job? = null

    val scale: Float get() = viewport.width / WORLD_WIDTH * zoom

    fun toWorld(p: Offset): Offset = if (scale == 0f) Offset.Zero else (p - offset) / scale

    fun resize(size: Size, height: Float) {
        if (size == viewport && height == worldHeight) return
        viewport = size
        worldHeight = height
        moveTo(zoom, offset)
    }

    fun stop() { motion?.cancel() }

    fun transform(centroid: Offset, pan: Offset, factor: Float) {
        val next = (zoom * factor).coerceIn(1f, MAX_ZOOM)
        moveTo(next, centroid - (centroid - offset) * (next / zoom) + pan)
    }

    fun fling(velocity: Offset) {
        stop()
        motion = scope.launch {
            var last = 0f
            val speed = velocity.getDistance()
            if (speed < 100f) return@launch
            val direction = velocity / speed
            AnimationState(0f, speed).animateDecay(exponentialDecay(1.4f)) {
                val before = offset
                moveTo(zoom, offset + direction * (value - last))
                last = value
                if (offset == before) cancelAnimation()
            }
        }
    }

    fun focus(rect: Rect?) {
        stop()
        val base = viewport.width / WORLD_WIDTH
        if (base == 0f) return
        val target = rect ?: Rect(0f, 0f, WORLD_WIDTH, 0f)
        val fit = if (rect == null) 1f
        else (minOf(viewport.width / rect.width, viewport.height / rect.height) / base * 0.94f).coerceIn(1f, MAX_ZOOM)
        val end = if (rect == null) Offset.Zero
        else Offset(viewport.width / 2, viewport.height / 2) - target.center * (base * fit)
        val startZoom = zoom
        val start = offset
        motion = scope.launch {
            Animatable(0f).animateTo(1f, tween(320, easing = FastOutSlowInEasing)) {
                moveTo(startZoom + (fit - startZoom) * value, start + (end - start) * value)
            }
        }
    }

    private fun moveTo(z: Float, o: Offset) {
        zoom = z
        val height = worldHeight * scale
        offset = Offset(
            o.x.coerceIn(viewport.width - viewport.width * z, 0f),
            o.y.coerceIn(minOf(0f, viewport.height - height), 0f),
        )
    }
}
