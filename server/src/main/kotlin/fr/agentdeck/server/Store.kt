package fr.agentdeck.server

import fr.agentdeck.shared.Agent
import fr.agentdeck.shared.AgentState
import fr.agentdeck.shared.DeckJson
import fr.agentdeck.shared.HookEvent
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

private const val DAY = 24 * 3600_000L

class Store(private val file: File, private val folders: Folders) {
    private val sessions = LinkedHashMap<String, Tracked>()

    init {
        if (file.exists()) runCatching { DeckJson.decodeFromString<List<Tracked>>(file.readText()) }
            .getOrElse {
                file.renameTo(File(file.path + ".illisible")); emptyList()
            }.forEach { sessions[it.agent.id] = it }
    }

    @Synchronized
    fun apply(e: HookEvent) {
        val folder = folders.folderOf(e.cwd)
        val old = sessions[e.sessionId]
        if (old == null && folder == null) return
        val next = reduce(old, e, folder ?: old!!.agent.folder) ?: return
        if (next != old) { sessions[e.sessionId] = next; save() }
    }

    @Synchronized
    fun markSeen(id: String): Boolean {
        val t = sessions[id] ?: return false
        if (t.agent.state == AgentState.DONE || t.agent.state == AgentState.FAILED) {
            sessions[id] = t.copy(agent = t.agent.copy(state = AgentState.SEEN)); save()
        }
        return true
    }

    @Synchronized
    fun checkProcesses(alive: (Long) -> Boolean) {
        val dead = sessions.values.filter {
            it.pid != null && it.agent.state in setOf(AgentState.WORKING, AgentState.WAITING) && !alive(it.pid)
        }

        dead.forEach { t ->
            val a = t.agent
            sessions[a.id] = Tracked(a.copy(state = AgentState.FAILED, workedMs = a.elapsedMs(a.updatedAt), runningSince = null))
        }
        if (dead.isNotEmpty()) save()
    }

    @Synchronized
    fun agents(now: Long): List<Agent> {
        if (sessions.values.removeIf { it.agent.state == AgentState.SEEN && now - it.agent.updatedAt > 3 * DAY }) save()
        return sessions.values.map { it.agent }
    }

    private fun save() {
        file.parentFile.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(DeckJson.encodeToString(sessions.values.toList()))
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
