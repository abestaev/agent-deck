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
        File(this, "boutique/site/.git").mkdirs()
        File(this, "boutique/site/src").mkdirs()
    }
    private val folders = Folders(root)
    private fun store() = Store(File(root, "data/sessions.json"), folders)
    private fun ev(name: String, at: Long, bg: Boolean = false, sub: Boolean = false) =
        HookEvent("s1", name, at, "$root/boutique/site", title = "Tarifs", pid = 42, backgroundWork = bg, isSubagent = sub)
    private fun Store.one() = agents(0).single()

    @Test fun `le minuteur suit le prompt et repart de zero au suivant`() {
        val s = store()
        s.apply(ev("SessionStart", 0)); assertTrue(s.agents(0).isEmpty())
        s.apply(ev("UserPromptSubmit", 10_000))
        assertEquals(WORKING, s.one().state); assertEquals(5_000, s.one().elapsedMs(15_000))
        s.apply(ev("Stop", 70_000))
        assertEquals(DONE, s.one().state); assertEquals(60_000, s.one().elapsedMs(999_000))
        s.apply(ev("UserPromptSubmit", 200_000))
        assertEquals(1_000, s.one().elapsedMs(201_000))
    }

    @Test fun `l'attente d'une reponse met le minuteur en pause`() {
        val s = store()
        s.apply(ev("UserPromptSubmit", 0)); s.apply(ev("Waiting", 10_000))
        assertEquals(WAITING, s.one().state); assertEquals(10_000, s.one().elapsedMs(500_000))
        s.apply(ev("PostToolUse", 400_000, sub = true)); assertEquals(WAITING, s.one().state)
        s.apply(ev("PostToolUse", 500_000)); s.apply(ev("Stop", 505_000))
        assertEquals(15_000, s.one().elapsedMs(0))
    }

    @Test fun `l'autorisation donnee a un sous-agent relance le minuteur`() {
        val s = store()
        s.apply(ev("UserPromptSubmit", 0)); s.apply(ev("WaitingPermission", 10))
        s.apply(ev("PostToolUse", 20, sub = true)); assertEquals(WORKING, s.one().state)
    }

    @Test fun `sans nom, le titre est celui du premier prompt`() {
        val s = store(); val e = ev("UserPromptSubmit", 0).copy(title = null)
        s.apply(e.copy(prompt = "Un")); s.apply(e.copy(prompt = "Deux", at = 1)); assertEquals("Un", s.one().title)
        s.apply(e.copy(title = "Nom", at = 2)); assertEquals("Nom", s.one().title)
    }

    @Test fun `un evenement en retard ne reveille pas une session finie`() {
        val s = store()
        s.apply(ev("UserPromptSubmit", 0)); s.apply(ev("Stop", 100)); s.apply(ev("PostToolUse", 90))
        assertEquals(DONE, s.one().state)
    }

    @Test fun `les sous-agents en cours gardent la session au travail avec le meme minuteur`() {
        val s = store()
        s.apply(ev("UserPromptSubmit", 0)); s.apply(ev("Stop", 1_000, bg = true)); assertEquals(WORKING, s.one().state)
        s.apply(ev("UserPromptSubmit", 2_000)); assertEquals(3_000, s.one().elapsedMs(3_000))
    }

    @Test fun `ouvrir un carre le rend gris, sauf s'il travaille`() {
        val s = store()
        s.apply(ev("UserPromptSubmit", 0)); s.markSeen("s1"); assertEquals(WORKING, s.one().state)
        s.apply(ev("Stop", 1)); s.markSeen("s1"); assertEquals(SEEN, s.one().state)
        assertEquals(SEEN, store().one().state)
    }

    @Test fun `un processus mort n'a plus l'air de travailler`() {
        val s = store()
        s.apply(ev("UserPromptSubmit", 0)); s.checkProcesses { true }; assertEquals(WORKING, s.one().state)
        s.checkProcesses { false }; assertEquals(FAILED, s.one().state)
    }

    @Test fun `chaque session est rangee dans son depot`() {
        assertEquals("boutique/site", folders.folderOf("$root/boutique/site/src"))
        assertEquals("boutique/site", folders.folderOf("$root/boutique/site/.claude/worktrees/x"))
        assertEquals("boutique", folders.folderOf("$root/boutique"))
        assertEquals("", folders.folderOf("$root"))
        assertNull(folders.folderOf("/tmp"))
        assertNull(folders.folderOf("$root-autre"))
    }

    @Test fun `les dossiers sont imbriques et connaissent leur depot GitHub`() {
        File(root, "boutique/site/.git/config").writeText("[remote \"origin\"]\n\turl = git@github.com:moi/site.git\n")
        File(root, "vide").mkdirs()
        val tree = folders.tree(setOf("", "notes"))
        assertEquals(listOf("boutique", "boutique/site", "notes"), tree.map { it.path })
        assertEquals("moi/site", tree[1].githubRepo)
    }

    @Test fun `l'API exige le code d'acces`() = testApplication {
        val s = store()
        application { deckModule(s, folders, "racine", "bon-code-d-acces") }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/deck").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/deck") { bearerAuth("faux") }.status)
        val r = client.post("/api/events") {
            bearerAuth("bon-code-d-acces"); contentType(ContentType.Application.Json)
            setBody("""{"sessionId":"s1","event":"UserPromptSubmit","at":5,"cwd":"$root/boutique/site","title":"Tarifs"}""")
        }
        assertEquals(HttpStatusCode.NoContent, r.status)
        assertTrue("Tarifs" in client.get("/api/deck") { bearerAuth("bon-code-d-acces") }.bodyAsText())
    }
}
