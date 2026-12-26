package fr.agentdeck.server

import fr.agentdeck.shared.AgentState.*
import fr.agentdeck.shared.HookEvent
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeckTest {
    private val root: File = Files.createTempDirectory("deck").toFile().apply {
        File(this, "shop/site/.git").mkdirs()
        File(this, "shop/site/src").mkdirs()
    }
    private val folders = Folders(root)
    private fun store() = Store(File(root, "data/sessions.json"), folders)
    private fun ev(name: String, at: Long, bg: Boolean = false, sub: Boolean = false) =
        HookEvent("s1", name, at, "$root/shop/site", title = "Pricing", pid = 42, backgroundWork = bg, isSubagent = sub)
    private fun Store.one() = agents(0).single()

    @Test fun `timer follows the prompt and restarts with the next one`() {
        val s = store()
        s.apply(ev("SessionStart", 0)); assertTrue(s.agents(0).isEmpty())
        s.apply(ev("UserPromptSubmit", 10_000))
        assertEquals(WORKING, s.one().state); assertEquals(5_000, s.one().elapsedMs(15_000))
        s.apply(ev("Stop", 70_000))
        assertEquals(DONE, s.one().state); assertEquals(60_000, s.one().elapsedMs(999_000))
        s.apply(ev("UserPromptSubmit", 200_000))
        assertEquals(1_000, s.one().elapsedMs(201_000))
    }

    @Test fun `waiting for an answer pauses the timer`() {
        val s = store()
        s.apply(ev("UserPromptSubmit", 0)); s.apply(ev("Waiting", 10_000))
        assertEquals(WAITING, s.one().state); assertEquals(10_000, s.one().elapsedMs(500_000))
        s.apply(ev("PostToolUse", 400_000, sub = true)); assertEquals(WAITING, s.one().state)
        s.apply(ev("PostToolUse", 500_000)); s.apply(ev("Stop", 505_000))
        assertEquals(15_000, s.one().elapsedMs(0))
    }

    @Test fun `permission granted to a subagent resumes the timer`() {
        val s = store()
        s.apply(ev("UserPromptSubmit", 0)); s.apply(ev("WaitingPermission", 10))
        s.apply(ev("PostToolUse", 20, sub = true)); assertEquals(WORKING, s.one().state)
    }

    @Test fun `untitled chats use their first prompt`() {
        val s = store(); val e = ev("UserPromptSubmit", 0).copy(title = null)
        s.apply(e.copy(prompt = "One")); s.apply(e.copy(prompt = "Two", at = 1)); assertEquals("One", s.one().title)
        s.apply(e.copy(title = "Name", at = 2)); assertEquals("Name", s.one().title)
    }

    @Test fun `a late event does not wake a finished session`() {
        val s = store()
        s.apply(ev("UserPromptSubmit", 0)); s.apply(ev("Stop", 100)); s.apply(ev("PostToolUse", 90))
        assertEquals(DONE, s.one().state)
    }

    @Test fun `running subagents keep the session working on the same timer`() {
        val s = store()
        s.apply(ev("UserPromptSubmit", 0)); s.apply(ev("Stop", 1_000, bg = true)); assertEquals(WORKING, s.one().state)
        s.apply(ev("UserPromptSubmit", 2_000)); assertEquals(3_000, s.one().elapsedMs(3_000))
    }

    @Test fun `opening a tile marks it seen unless it is working`() {
        val s = store()
        s.apply(ev("UserPromptSubmit", 0)); s.markSeen("s1"); assertEquals(WORKING, s.one().state)
        s.apply(ev("Stop", 1)); s.markSeen("s1"); assertEquals(SEEN, s.one().state)
        assertEquals(SEEN, store().one().state)
    }

    @Test fun `a dead process no longer looks busy`() {
        val s = store()
        s.apply(ev("UserPromptSubmit", 0)); s.checkProcesses { true }; assertEquals(WORKING, s.one().state)
        s.checkProcesses { false }; assertEquals(FAILED, s.one().state)
    }

    @Test fun `each session belongs to its repository`() {
        assertEquals("shop/site", folders.folderOf("$root/shop/site/src"))
        assertEquals("shop/site", folders.folderOf("$root/shop/site/.claude/worktrees/x"))
        assertEquals("shop", folders.folderOf("$root/shop"))
        assertEquals("", folders.folderOf("$root"))
        assertNull(folders.folderOf("/tmp"))
        assertNull(folders.folderOf("$root-other"))
    }

    @Test fun `folders are nested and know their GitHub repository`() {
        File(root, "shop/site/.git/config").writeText("[remote \"origin\"]\n\turl = git@github.com:me/site.git\n")
        File(root, "empty").mkdirs()
        val tree = folders.tree(setOf("", "notes"))
        assertEquals(listOf("notes", "shop", "shop/site"), tree.map { it.path })
        assertEquals("me/site", tree[2].githubRepo)
    }

    @Test fun `the API requires the access code`() = testApplication {
        val s = store()
        application { deckModule(s, folders, "root", "right-access-code") }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/deck").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/deck") { bearerAuth("wrong") }.status)
        val r = client.post("/api/events") {
            bearerAuth("right-access-code"); contentType(ContentType.Application.Json)
            setBody("""{"sessionId":"s1","event":"UserPromptSubmit","at":5,"cwd":"$root/shop/site","title":"Pricing"}""")
        }
        assertEquals(HttpStatusCode.NoContent, r.status)
        assertTrue("Pricing" in client.get("/api/deck") { bearerAuth("right-access-code") }.bodyAsText())
    }
}
