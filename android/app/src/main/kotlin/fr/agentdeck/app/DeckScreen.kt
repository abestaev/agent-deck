package fr.agentdeck.app

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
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
    val camera = remember { Camera(scope) }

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

    val layout = remember(deck) { deck?.let(::layoutDeck) }
    val focused by remember(layout) {
        derivedStateOf {
            val center = camera.toWorld(Offset(camera.viewport.width / 2, camera.viewport.height / 2))
            if (camera.zoom < 1.25f) null
            else layout?.folders?.filter {
                it.rect.contains(center) && (it.rect.width * camera.scale > camera.viewport.width * 0.7f || it.rect.height * camera.scale > camera.viewport.height * 0.7f)
            }?.maxByOrNull { it.depth }
        }
    }
    BackHandler(camera.zoom > 1.05f) {
        val parent = focused?.path?.substringBeforeLast('/', "")
        camera.focus(layout?.folders?.firstOrNull { !parent.isNullOrEmpty() && it.path == parent && it.rect.width < WORLD_WIDTH * 0.9f }?.rect)
    }

    fun newChat(path: String) {
        val repo = deck?.folders?.firstOrNull { it.path == path }?.githubRepo
        if (repo == null) Toast.makeText(context, "Pick the folder in Claude", Toast.LENGTH_SHORT).show()
        openClaude(context, newChatUrl(repo))
    }

    fun open(tile: TileBox) {
        val agent = tile.agent ?: return newChat(tile.folder)
        if (agent.state == AgentState.DONE || agent.state == AgentState.FAILED) {
            deck = deck?.let { d -> d.copy(agents = d.agents.map { if (it.id == agent.id) it.copy(state = AgentState.SEEN) else it }) }
            scope.launch { runCatching { api.markSeen(session, agent.id) } }
        }
        if (agent.url == null) Toast.makeText(context, "Remote Control is off for this chat, opening your sessions", Toast.LENGTH_LONG).show()
        openClaude(context, agent.url ?: CLAUDE_CODE_URL)
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ camera.focus(null) }) { Text(deck?.rootName ?: "Agent Deck", fontWeight = if (focused == null) FontWeight.Bold else null) }
            focused?.path?.takeIf { it.isNotEmpty() }?.split('/')?.runningReduce { a, b -> "$a/$b" }?.forEach { path ->
                Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton({ camera.focus(layout?.folders?.firstOrNull { it.path == path }?.rect) }, Modifier.weight(1f, fill = false)) {
                    Text(path.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (path == focused?.path) FontWeight.Bold else null)
                }
            }
        }
        if (offline) Text(
            "Can't reach your computer. Timers are paused, retrying…",
            Modifier.fillMaxWidth().background(Color(0xFFFFD91A)).padding(12.dp, 8.dp), color = Color(0xFF111111),
        )
        if (layout == null) Text(if (offline) "" else "Loading…", Modifier.weight(1f).padding(24.dp))
        else DeckMap(layout, camera, { now }, onTile = ::open, onFolder = { camera.focus(it.rect) }, modifier = Modifier.weight(1f).fillMaxWidth())
        if (layout != null) Button(
            { newChat(focused?.path.orEmpty()) },
            Modifier.fillMaxWidth().padding(12.dp).height(52.dp),
        ) { Text("New chat in ${focused?.name ?: deck?.rootName}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
        if (offline && deck == null) TextButton(onDisconnect, Modifier.align(Alignment.CenterHorizontally)) { Text("Change address") }
    }
}
