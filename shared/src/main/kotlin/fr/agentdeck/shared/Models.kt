package fr.agentdeck.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val DeckJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@Serializable
enum class AgentState { WORKING, WAITING, DONE, FAILED, SEEN }

@Serializable
data class Agent(
    val id: String,

    val folder: String,
    val title: String,
    val state: AgentState,

    val workedMs: Long = 0,

    val runningSince: Long? = null,

    val updatedAt: Long,

    val url: String? = null,
) {
    fun elapsedMs(now: Long): Long = workedMs + (runningSince?.let { (now - it).coerceAtLeast(0) } ?: 0)
}

@Serializable
data class Folder(val path: String, val name: String, val githubRepo: String? = null)

@Serializable
data class DeckSnapshot(

    val now: Long,
    val rootName: String,
    val folders: List<Folder>,
    val agents: List<Agent>,
)

@Serializable
data class HookEvent(
    val sessionId: String,
    val event: String,
    val at: Long,
    val cwd: String,

    val title: String? = null,

    val prompt: String? = null,
    val url: String? = null,
    val pid: Long? = null,
    val isSubagent: Boolean = false,

    val backgroundWork: Boolean = false,
)

object ApiPaths {
    const val HEALTH = "/health"
    const val DECK = "/api/deck"
    const val EVENTS = "/api/events"
    const val AGENTS = "/api/agents"
}
