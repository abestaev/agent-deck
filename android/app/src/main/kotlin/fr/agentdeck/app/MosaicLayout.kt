package fr.agentdeck.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import fr.agentdeck.shared.Agent
import fr.agentdeck.shared.AgentState
import fr.agentdeck.shared.DeckSnapshot
import kotlin.math.abs

private const val GROUP_LABEL = 30f
private const val LABEL = 24f
private const val AREA_PER_TILE = 11500f
private const val SEEN_IN_OVERVIEW = 3
private const val SEEN_IN_FOLDER = 12

sealed interface Piece {
    val key: String
    val rect: Rect
}

data class LabelPiece(val path: String, val name: String, val group: Boolean, override val rect: Rect, val own: Boolean = false) : Piece {
    override val key get() = if (own) "own:$path" else "label:$path"
}

data class AgentPiece(val agent: Agent, override val rect: Rect) : Piece {
    override val key get() = "agent:${agent.id}"
}

data class EmptyPiece(val path: String, val name: String, val group: Boolean, override val rect: Rect) : Piece {
    override val key get() = "empty:$path"
}

data class Mosaic(val path: String, val size: Size, val pieces: List<Piece>, val regions: Map<String, Rect>) {
    fun pieceAt(p: Offset): Piece? = pieces.firstOrNull { it.rect.contains(p) }

    fun childAt(p: Offset): String? =
        regions.filter { it.key != path && it.value.contains(p) }.keys.minByOrNull { it.length }
}

fun parentOf(path: String) = path.substringBeforeLast('/', "")

fun Agent.isUnder(path: String) = path.isEmpty() || folder == path || folder.startsWith("$path/")

private class Node(val path: String, val name: String, val agents: List<Agent>, val children: List<Node>, val own: Boolean = false) {
    val group get() = children.isNotEmpty()
    val active: Boolean get() = agents.isNotEmpty() || children.any { it.active }
    val weight: Float
        get() = when {
            !active -> 0.6f
            group -> children.sumOf { it.weight.toDouble() }.toFloat()
            else -> agents.sumOf { it.weight.toDouble() }.toFloat() + 0.18f
        }
}

private val Agent.weight get() = if (state == AgentState.SEEN) 0.88f else 1f

fun layoutMosaic(deck: DeckSnapshot, path: String, viewport: Size): Mosaic {
    val byFolder = deck.agents.groupBy { it.folder }
    val byParent = deck.folders.filter { it.path.isNotEmpty() }.groupBy { parentOf(it.path) }

    fun agentsOf(folder: String): List<Agent> {
        val (seen, active) = byFolder[folder].orEmpty().partition { it.state == AgentState.SEEN }
        return active + seen.sortedByDescending { it.updatedAt }.take(if (folder == path) SEEN_IN_FOLDER else SEEN_IN_OVERVIEW)
    }

    fun node(folder: String, name: String): Node {
        val agents = agentsOf(folder)
        val children = byParent[folder].orEmpty().map { node(it.path, it.name) }
        if (children.isEmpty()) return Node(folder, name, agents, children)
        val own = if (agents.isEmpty()) emptyList() else listOf(Node(folder, name, agents, emptyList(), own = true))
        return Node(folder, name, emptyList(), (own + children).sortedByDescending { it.active })
    }

    val root = node(path, if (path.isEmpty()) deck.rootName else path.substringAfterLast('/'))
    val size = Size(viewport.width, maxOf(viewport.height, root.weight * AREA_PER_TILE / viewport.width.coerceAtLeast(1f)))
    val pieces = mutableListOf<Piece>()
    val regions = mutableMapOf<String, Rect>()

    fun place(node: Node, area: Rect, top: Boolean) {
        if (!node.own) regions[node.path] = area
        if (!node.active && (!top || !node.group)) {
            pieces += EmptyPiece(node.path, node.name, node.group, area)
            return
        }
        var rest = area
        if (!top) {
            val height = if (node.group) GROUP_LABEL else LABEL
            pieces += LabelPiece(node.path, node.name, node.group, Rect(area.left, area.top, area.right, area.top + height), node.own)
            rest = Rect(area.left, area.top + height, area.right, area.bottom)
        }
        if (node.group) split(node.children, rest, { it.weight }) { child, r -> place(child, r, false) }
        else split(node.agents, rest, { it.weight }) { agent, r -> pieces += AgentPiece(agent, r) }
    }

    place(root, Rect(Offset.Zero, size), true)
    return Mosaic(path, size, pieces, regions)
}

private fun <T> split(items: List<T>, area: Rect, weight: (T) -> Float, place: (T, Rect) -> Unit) {
    if (items.size < 2) {
        items.forEach { place(it, area) }
        return
    }
    val total = items.sumOf { weight(it).toDouble() }.toFloat()
    var sum = 0f
    var cut = 1
    var share = 0.5f
    var gap = Float.MAX_VALUE
    for (i in 1 until items.size) {
        sum += weight(items[i - 1])
        val distance = abs(sum - total / 2)
        if (distance < gap - 1e-4f) {
            gap = distance
            cut = i
            share = sum / total
        }
    }
    val first: Rect
    val second: Rect
    if (area.width > area.height * 1.3f) {
        val x = area.left + area.width * share
        first = area.copy(right = x)
        second = area.copy(left = x)
    } else {
        val y = area.top + area.height * share
        first = area.copy(bottom = y)
        second = area.copy(top = y)
    }
    split(items.subList(0, cut), first, weight, place)
    split(items.subList(cut, items.size), second, weight, place)
}

fun formatShort(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes < 1 -> "${ms / 1000} s"
        minutes < 60 -> "$minutes min"
        else -> "${minutes / 60}h${(minutes % 60).toString().padStart(2, '0')}"
    }
}

fun formatLong(ms: Long): String {
    val s = ms / 1000
    val tail = "${(s / 60 % 60).toString().padStart(if (s >= 3600) 2 else 1, '0')}:${(s % 60).toString().padStart(2, '0')}"
    return if (s >= 3600) "${s / 3600}:$tail" else tail
}

fun Agent.clock(now: Long): String = elapsedMs(now).let {
    if (state == AgentState.WORKING || state == AgentState.WAITING) formatLong(it) else formatShort(it)
}
