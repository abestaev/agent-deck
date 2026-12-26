package fr.agentdeck.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import fr.agentdeck.shared.Agent
import fr.agentdeck.shared.AgentState
import fr.agentdeck.shared.DeckSnapshot

const val WORLD_WIDTH = 360f
const val TILE = 44f
private const val GAP = 6f
private const val PAD = 7f
private const val HEADER = 24f
private const val MARGIN = 10f
private const val MAX_SEEN = 8

data class FolderBox(val path: String, val name: String, val rect: Rect, val depth: Int)
data class TileBox(val folder: String, val agent: Agent?, val rect: Rect)
data class DeckLayout(val folders: List<FolderBox>, val tiles: List<TileBox>, val height: Float) {
    fun folderAt(p: Offset): FolderBox? = folders.filter { it.rect.contains(p) }.maxByOrNull { it.depth }
    fun tileAt(p: Offset): TileBox? = tiles.firstOrNull { it.rect.contains(p) }
}

private class Node(val path: String, val name: String, val agents: List<Agent>, val children: List<Node>)

fun layoutDeck(deck: DeckSnapshot): DeckLayout {
    val byFolder = deck.agents.groupBy { it.folder }.mapValues { (_, list) ->
        val (seen, active) = list.partition { it.state == AgentState.SEEN }
        active + seen.sortedByDescending { it.updatedAt }.take(MAX_SEEN)
    }

    fun nodes(parent: String): List<Node> = deck.folders
        .filter { it.path.substringBeforeLast('/', "") == parent }
        .map { Node(it.path, it.name, byFolder[it.path].orEmpty(), nodes(it.path)) }

    val folders = mutableListOf<FolderBox>()
    val tiles = mutableListOf<TileBox>()

    fun columns(list: List<Node>, x: Float, y: Float, width: Float, place: (Node, Float, Float, Float) -> Float): Float {
        val count = if (width >= 300f) 2 else 1
        val w = (width - GAP * (count - 1)) / count
        val bottoms = FloatArray(count) { y }
        list.forEach { node ->
            val c = bottoms.indices.minBy { bottoms[it] }
            bottoms[c] += place(node, x + c * (w + GAP), bottoms[c], w) + GAP
        }
        return bottoms.max() - y
    }

    fun place(node: Node, depth: Int, x: Float, y: Float, width: Float): Float {
        val slot = folders.size
        folders += FolderBox(node.path, node.name, Rect.Zero, depth)
        var bottom = y + HEADER
        if (node.agents.isNotEmpty() || node.children.isEmpty()) {
            val content = node.agents + null
            val perRow = ((width - 2 * PAD + GAP) / (TILE + GAP)).toInt().coerceAtLeast(1)
            content.forEachIndexed { i, agent ->
                val left = x + PAD + (i % perRow) * (TILE + GAP)
                val top = bottom + (i / perRow) * (TILE + GAP)
                tiles += TileBox(node.path, agent, Rect(Offset(left, top), Size(TILE, TILE)))
            }
            bottom += ((content.size + perRow - 1) / perRow) * (TILE + GAP)
        }
        if (node.children.isNotEmpty()) {
            bottom += columns(node.children, x + PAD, bottom, width - 2 * PAD) { n, cx, cy, w -> place(n, depth + 1, cx, cy, w) }
        }
        val height = bottom - y + PAD - GAP
        folders[slot] = folders[slot].copy(rect = Rect(Offset(x, y), Size(width, height)))
        return height
    }

    val full = WORLD_WIDTH - 2 * MARGIN
    var y = MARGIN
    byFolder[""]?.let { y += place(Node("", deck.rootName, it, emptyList()), 0, MARGIN, y, full) + GAP }
    val (parents, leaves) = nodes("").partition { it.children.isNotEmpty() }
    parents.forEach { y += place(it, 0, MARGIN, y, full) + GAP }
    y += columns(leaves, MARGIN, y, full) { n, cx, cy, w -> place(n, 0, cx, cy, w) }
    return DeckLayout(folders, tiles, y + MARGIN)
}

fun formatShort(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes < 1 -> "${ms / 1000}s"
        minutes < 60 -> "${minutes}m"
        else -> "${minutes / 60}h${(minutes % 60).toString().padStart(2, '0')}"
    }
}

fun formatLong(ms: Long): String {
    val s = ms / 1000
    val tail = "${(s / 60 % 60).toString().padStart(if (s >= 3600) 2 else 1, '0')}:${(s % 60).toString().padStart(2, '0')}"
    return if (s >= 3600) "${s / 3600}:$tail" else tail
}
