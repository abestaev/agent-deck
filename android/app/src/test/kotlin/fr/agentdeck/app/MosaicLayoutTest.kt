package fr.agentdeck.app

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import fr.agentdeck.shared.Agent
import fr.agentdeck.shared.AgentState
import fr.agentdeck.shared.DeckSnapshot
import fr.agentdeck.shared.Folder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MosaicLayoutTest {
    private val paths = listOf("shop", "shop/api", "shop/app", "shop/site", "blog", "notes")
    private val agents = (1..9).map { Agent("$it", "shop/site", "Chat $it", AgentState.DONE, updatedAt = 0) } +
        Agent("r", "", "Root", AgentState.WORKING, updatedAt = 0) + Agent("p", "shop", "Parent", AgentState.WAITING, updatedAt = 0)
    private val viewport = Size(360f, 520f)

    private fun deck(list: List<Agent>) = DeckSnapshot(0, "root", paths.map { Folder(it, it.substringAfterLast('/')) }, list)

    private fun Mosaic.agentIds() = pieces.filterIsInstance<AgentPiece>().map { it.agent.id }

    private fun assertInside(inner: Rect, outer: Rect) = assertTrue(
        inner.left >= outer.left - 0.1f && inner.top >= outer.top - 0.1f && inner.right <= outer.right + 0.1f && inner.bottom <= outer.bottom + 0.1f,
        "$inner outside $outer",
    )

    @Test fun `every session has exactly one tile inside its folder`() {
        val mosaic = layoutMosaic(deck(agents), "", viewport)
        assertEquals(agents.map { it.id }.sorted(), mosaic.agentIds().sorted())
        mosaic.pieces.filterIsInstance<AgentPiece>().forEach { assertInside(it.rect, mosaic.regions.getValue(it.agent.folder)) }
    }

    @Test fun `pieces never overlap and fill the screen`() {
        for (path in listOf("", "shop", "shop/site", "notes")) {
            val mosaic = layoutMosaic(deck(agents), path, viewport)
            mosaic.pieces.forEachIndexed { i, a ->
                mosaic.pieces.drop(i + 1).forEach { b -> assertTrue(!a.rect.deflate(0.1f).overlaps(b.rect.deflate(0.1f)), "$a $b") }
            }
            val covered = mosaic.pieces.sumOf { (it.rect.width * it.rect.height).toDouble() }
            assertEquals((mosaic.size.width * mosaic.size.height).toDouble(), covered, 10.0)
        }
    }

    @Test fun `opening a folder only shows what it contains`() {
        assertEquals(setOf("p") + (1..9).map { "$it" }, layoutMosaic(deck(agents), "shop", viewport).agentIds().toSet())
        assertEquals((1..9).map { "$it" }.toSet(), layoutMosaic(deck(agents), "shop/site", viewport).agentIds().toSet())
        assertTrue(layoutMosaic(deck(agents), "notes", viewport).pieces.single() is EmptyPiece)
    }

    @Test fun `many sessions make the mosaic taller instead of shrinking tiles`() {
        val many = (1..60).map { Agent("m$it", "shop/site", "Chat $it", AgentState.WORKING, updatedAt = 0) }
        val mosaic = layoutMosaic(deck(many), "", viewport)
        assertTrue(mosaic.size.height > viewport.height)
        assertTrue(mosaic.pieces.filterIsInstance<AgentPiece>().all { it.rect.width >= 64f && it.rect.height >= 52f })
    }

    @Test fun `folders with sessions come first`() {
        val mosaic = layoutMosaic(deck(listOf(Agent("n", "notes", "Note", AgentState.DONE, updatedAt = 0))), "", viewport)
        assertEquals("notes", (mosaic.pieces.first() as LabelPiece).path)
    }

    @Test fun `pinching finds the outermost folder under the fingers`() {
        val mosaic = layoutMosaic(deck(agents), "", viewport)
        assertEquals("shop", mosaic.childAt(mosaic.regions.getValue("shop/site").center))
        assertEquals("shop/site", layoutMosaic(deck(agents), "shop", viewport).let { it.childAt(it.regions.getValue("shop/site").center) })
    }

    @Test fun `readable durations`() {
        assertEquals("42 s", formatShort(42_000)); assertEquals("38 min", formatShort(2_280_000)); assertEquals("1h05", formatShort(3_900_000))
        assertEquals("0:42", formatLong(42_000)); assertEquals("1:05:09", formatLong(3_909_000))
    }
}
