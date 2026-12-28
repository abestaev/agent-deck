package fr.agentdeck.app

import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import fr.agentdeck.shared.Agent
import fr.agentdeck.shared.AgentState
import fr.agentdeck.shared.DeckSnapshot

private const val ENTER_ZOOM = 1.18f
private const val LEAVE_ZOOM = 0.86f

@Composable
fun MosaicView(
    deck: DeckSnapshot, path: String, now: () -> Long,
    onAgent: (Agent) -> Unit, onFolder: (String) -> Unit, onNewChat: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val folderClick by rememberUpdatedState(onFolder)
    val scroll = rememberScrollState()
    val density = LocalDensity.current.density
    val motion = remember { MosaicMotion() }
    val currentPath by rememberUpdatedState(path)
    var pinch by remember { mutableFloatStateOf(1f) }
    var pinchCenter by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(
        modifier.clipToBounds().pointerInput(density) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var pinching = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pressed = event.changes.count { it.pressed }
                    if (pressed == 0) {
                        if (pinching) event.changes.forEach { it.consume() }
                        break
                    }
                    if (pressed > 1) {
                        if (!pinching) {
                            pinching = true
                            pinchCenter = event.calculateCentroid(useCurrent = true)
                        }
                        pinch = (pinch * event.calculateZoom()).coerceIn(0.5f, 3f)
                    }
                    if (pinching) event.changes.forEach { it.consume() }
                }
                if (pinching) {
                    if (pinch > ENTER_ZOOM) {
                        val point = (pinchCenter + Offset(0f, scroll.value.toFloat())) / density
                        motion.mosaic?.childAt(point)?.let(folderClick)
                    } else if (pinch < LEAVE_ZOOM && currentPath.isNotEmpty()) folderClick(parentOf(currentPath))
                }
                pinch = 1f
            }
        },
    ) {
        val viewport = Size(maxWidth.value, maxHeight.value)
        val mosaic = remember(deck, path, viewport) { layoutMosaic(deck, path, viewport) }
        LaunchedEffect(mosaic) {
            val offset = scroll.value / density
            if (motion.mosaic?.path != mosaic.path) scroll.scrollTo(0)
            motion.show(mosaic, offset)
        }

        fun open(piece: Piece) = when (piece) {
            is AgentPiece -> onAgent(piece.agent)
            is LabelPiece -> onFolder(piece.path)
            is EmptyPiece -> if (piece.group) onFolder(piece.path) else onNewChat(piece.path)
        }

        val click by rememberUpdatedState(::open)
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val shown = pinch.coerceIn(0.8f, 1.35f)
                    scaleX = shown
                    scaleY = shown
                    if (size.width > 0f && size.height > 0f) {
                        transformOrigin = TransformOrigin(pinchCenter.x / size.width, pinchCenter.y / size.height)
                    }
                }
                .verticalScroll(scroll),
        ) {
            Box(
                Modifier.fillMaxWidth().height(mosaic.size.height.dp)
                    .semantics {
                        contentDescription = "Agent mosaic"
                        customActions = mosaic.pieces.map { piece ->
                            CustomAccessibilityAction(piece.description()) { open(piece); true }
                        }
                    }
                    .pointerInput(density) {
                        detectTapGestures { tap -> motion.mosaic?.pieceAt(tap / density)?.let { click(it) } }
                    },
            ) {
                Tiles(motion, now)
                Signals(motion, mosaic, now)
            }
        }
    }
}

private fun Piece.description() = when (this) {
    is AgentPiece -> "${agent.title}, ${agent.state.label}"
    is LabelPiece -> "Open folder $name"
    is EmptyPiece -> if (group) "Open folder $name" else "New chat in $name"
}

@Composable
private fun Tiles(motion: MosaicMotion, now: () -> Long) {
    val measurer = rememberTextMeasurer(cacheSize = 512)
    Canvas(Modifier.fillMaxSize()) {
        val time = now()
        val progress = motion.progress
        motion.pieces.forEach { drawPiece(it, progress, measurer, time) }
    }
}

@Composable
private fun Signals(motion: MosaicMotion, mosaic: Mosaic, now: () -> Long) {
    val states = mosaic.pieces.mapNotNull { (it as? AgentPiece)?.agent?.state }
    if (states.none { it == AgentState.WORKING || it.callsUser }) return
    val transition = rememberInfiniteTransition(label = "signals")
    val spin = transition.animateFloat(0f, 360f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "spin")
    val glow = transition.animateFloat(0f, 0.95f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow")
    Canvas(Modifier.fillMaxSize()) {
        val time = now()
        val progress = motion.progress
        motion.pieces.forEach { drawSignal(it, progress, spin.value, glow.value, time) }
    }
}
