package fr.agentdeck.server

import fr.agentdeck.shared.Agent
import fr.agentdeck.shared.AgentState
import fr.agentdeck.shared.AgentState.DONE
import fr.agentdeck.shared.AgentState.FAILED
import fr.agentdeck.shared.AgentState.SEEN
import fr.agentdeck.shared.AgentState.WAITING
import fr.agentdeck.shared.AgentState.WORKING
import fr.agentdeck.shared.HookEvent
import kotlinx.serialization.Serializable

@Serializable
data class Tracked(
    val agent: Agent,
    val pid: Long? = null,

    val permission: Boolean = false,
)

private const val UNTITLED = "Sans titre"

private fun Agent.freeze(state: AgentState, at: Long) =
    copy(state = state, workedMs = elapsedMs(at), runningSince = null)

fun reduce(old: Tracked?, e: HookEvent, folder: String): Tracked? {
    if (old != null && e.at < old.agent.updatedAt) return old

    if (old == null && e.event in setOf("SessionStart", "SessionEnd")) return null

    val base = old?.agent ?: Agent(e.sessionId, folder, UNTITLED, SEEN, updatedAt = e.at)

    val a = base.copy(title = e.title ?: base.title.takeIf { it != UNTITLED } ?: e.prompt ?: UNTITLED, url = e.url, updatedAt = e.at)

    val next = when (e.event) {
        "UserPromptSubmit" ->

            if (a.state == WORKING) a
            else a.copy(state = WORKING, workedMs = 0, runningSince = e.at)

        "Waiting", "WaitingPermission" -> a.freeze(WAITING, e.at)

        "PostToolUse", "PostToolUseFailure" -> when {
            e.isSubagent && old?.permission != true -> a
            a.state == WAITING -> a.copy(state = WORKING, runningSince = e.at)

            old == null -> a.copy(state = WORKING, runningSince = e.at)
            else -> a
        }

        "Stop" -> when {
            e.backgroundWork && a.state == WORKING -> a
            old == null || a.state == SEEN -> a
            else -> a.freeze(DONE, e.at)
        }

        "StopFailure" -> a.freeze(FAILED, e.at)

        "Interrupt" -> a.freeze(SEEN, e.at)
        "SessionStart", "SessionEnd" -> if (a.state == WORKING || a.state == WAITING) a.freeze(SEEN, e.at) else a
        else -> a
    }
    return Tracked(
        next,
        pid = if (e.event == "SessionEnd") null else e.pid ?: old?.pid,
        permission = next.state == WAITING && (e.event == "WaitingPermission" || (e.event != "Waiting" && old?.permission == true)),
    )
}
