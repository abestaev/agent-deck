package fr.agentdeck.app

import fr.agentdeck.shared.Agent
import fr.agentdeck.shared.AgentState
import fr.agentdeck.shared.DeckSnapshot
import fr.agentdeck.shared.Folder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeckLayoutTest {
    private val paths = listOf("shop", "shop/api", "shop/app", "shop/site", "blog", "notes")
    private val agents = (1..9).map { Agent("$it", "shop/site", "Chat $it", AgentState.DONE, updatedAt = 0) } +
        Agent("r", "", "Root", AgentState.WORKING, updatedAt = 0) + Agent("p", "shop", "Parent", AgentState.WAITING, updatedAt = 0)
    private val layout = layoutDeck(DeckSnapshot(0, "root", paths.map { Folder(it, it.substringAfterLast('/')) }, agents))

    @Test fun `every session has a tile inside its folder`() {
        assertEquals(agents.map { it.id }.toSet(), layout.tiles.mapNotNull { it.agent?.id }.toSet())
        layout.tiles.forEach { t ->
            val box = layout.folders.single { it.path == t.folder }.rect
            assertTrue(box.contains(t.rect.topLeft) && t.rect.right <= box.right && t.rect.bottom <= box.bottom, "$t outside $box")
        }
    }

    @Test fun `tiles and sibling folders never overlap`() {
        layout.tiles.forEachIndexed { i, a -> layout.tiles.drop(i + 1).forEach { b -> assertTrue(!a.rect.overlaps(b.rect)) } }
        layout.folders.forEachIndexed { i, a -> layout.folders.drop(i + 1).filter { it.depth == a.depth }.forEach { b -> assertTrue(!a.rect.overlaps(b.rect), "$a $b") } }
        layout.tiles.forEach { t -> assertEquals(t.folder, layout.folderAt(t.rect.center)?.path) }
    }

    @Test fun `readable durations`() {
        assertEquals("42s", formatShort(42_000)); assertEquals("1h05", formatShort(3_900_000))
        assertEquals("0:42", formatLong(42_000)); assertEquals("1:05:09", formatLong(3_909_000))
    }
}
