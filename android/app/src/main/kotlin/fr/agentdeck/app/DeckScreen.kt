package fr.agentdeck.app

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import fr.agentdeck.shared.Agent
import fr.agentdeck.shared.AgentState
import fr.agentdeck.shared.DeckSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DeckScreen(session: Session, api: Api, onDisconnect: () -> Unit) {
    var deck by remember { mutableStateOf<DeckSnapshot?>(null) }
    var offline by remember { mutableStateOf(false) }
    var clockGap by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var openPath by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(session) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try {
                    val fresh = api.deck(session)
                    clockGap = fresh.now - System.currentTimeMillis()
                    if (deck?.copy(now = 0) != fresh.copy(now = 0)) deck = fresh
                    offline = false
                } catch (e: CancellationException) {
                    throw e
                } catch (e: WrongCodeException) {
                    onDisconnect()
                } catch (e: Exception) {
                    offline = true
                }
                delay(2_000)
            }
        }
    }
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                if (!offline) now = System.currentTimeMillis() + clockGap
                delay(1_000)
            }
        }
    }

    val path = openPath.takeIf { p -> p.isEmpty() || deck == null || deck?.folders?.any { it.path == p } == true }.orEmpty()
    BackHandler(path.isNotEmpty()) { openPath = parentOf(path) }

    fun newChat(path: String) {
        val repo = deck?.folders?.firstOrNull { it.path == path }?.githubRepo
        if (repo == null) Toast.makeText(context, "Pick the folder in Claude", Toast.LENGTH_SHORT).show()
        openClaude(context, newChatUrl(repo))
    }

    fun open(agent: Agent) {
        if (agent.state == AgentState.DONE || agent.state == AgentState.FAILED) {
            deck = deck?.let { d -> d.copy(agents = d.agents.map { if (it.id == agent.id) it.copy(state = AgentState.SEEN) else it }) }
            scope.launch { runCatching { api.markSeen(session, agent.id) } }
        }
        if (agent.url == null) Toast.makeText(context, "Remote Control is off for this chat, opening your sessions", Toast.LENGTH_LONG).show()
        openClaude(context, agent.url ?: CLAUDE_CODE_URL)
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        DeckHeader(deck, path) { openPath = it }
        if (offline) Text(
            "Can't reach your computer. Timers are paused, retrying…",
            Modifier.fillMaxWidth().padding(16.dp, 4.dp).background(AgentState.WAITING.colors.fill, RoundedCornerShape(9.dp)).padding(12.dp, 8.dp),
            color = AgentState.WAITING.colors.text, style = MaterialTheme.typography.bodyMedium,
        )
        val shown = deck
        if (shown == null) {
            Text(if (offline) "" else "Loading…", Modifier.weight(1f).padding(16.dp), color = Ink.soft)
            if (offline) TextButton(onDisconnect, Modifier.align(Alignment.CenterHorizontally)) { Text("Change address") }
            return@Column
        }
        MosaicView(
            shown, path, { now }, onAgent = ::open, onFolder = { openPath = it }, onNewChat = ::newChat,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
        )
        Button(
            { newChat(path) }, Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 14.dp).height(54.dp), shape = RoundedCornerShape(12.dp),
        ) {
            Text(
                "+  New chat in ${folderName(shown, path)}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private fun folderName(deck: DeckSnapshot?, path: String) = if (path.isEmpty()) deck?.rootName ?: "Agent Deck" else path.substringAfterLast('/')

private fun summary(agents: List<Agent>): String {
    val waiting = agents.count { it.state == AgentState.WAITING }
    val ready = agents.count { it.state == AgentState.DONE }
    return listOfNotNull(
        if (waiting == 0) null else if (waiting == 1) "1 needs you" else "$waiting need you",
        if (ready == 0) null else "$ready to open",
    ).joinToString(", ").ifEmpty { if (agents.any { it.state == AgentState.WORKING }) "Nothing for you yet" else "All quiet" }
}

@Composable
private fun DeckHeader(deck: DeckSnapshot?, path: String, onFolder: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(40.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            if (path.isEmpty()) Text("Agent Deck", color = Ink.soft, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            else {
                val parents = path.split('/').runningReduce { a, b -> "$a/$b" }.dropLast(1)
                Crumb("‹  ${folderName(deck, "")}") { onFolder("") }
                parents.forEach { parent ->
                    Text("/", color = Ink.soft, fontSize = 15.sp)
                    Crumb(folderName(deck, parent)) { onFolder(parent) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                folderName(deck, path), Modifier.weight(1f).alignByBaseline(), fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.025).em,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            deck?.let { d ->
                Text(
                    remember(d, path) { summary(d.agents.filter { it.isUnder(path) }) },
                    Modifier.alignByBaseline(), color = Ink.soft, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun Crumb(name: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxHeight().clickable(onClick = onClick).padding(end = 8.dp, start = 4.dp), contentAlignment = Alignment.Center) {
        Text(name, color = Ink.soft, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
