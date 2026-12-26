package fr.agentdeck.server

import fr.agentdeck.shared.ApiPaths
import fr.agentdeck.shared.DeckJson
import fr.agentdeck.shared.DeckSnapshot
import fr.agentdeck.shared.HookEvent
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.UserIdPrincipal
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.bearer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.concurrent.fixedRateTimer

fun main() {
    fun env(name: String, default: String) = System.getenv(name)?.takeIf { it.isNotBlank() } ?: default
    val root = File(requireNotNull(System.getenv("AGENTDECK_ROOT")) { "AGENTDECK_ROOT is not set: it must point to the folder that contains your projects" })
    val data = File(env("AGENTDECK_DATA", "data")).absoluteFile

    val host = env("AGENTDECK_HOST", "127.0.0.1")
    val port = env("AGENTDECK_PORT", "8790").toInt()

    val folders = Folders(root)
    val store = Store(File(data, "sessions.json"), folders)
    val token = loadToken(File(data, "token"))
    val watcher = fixedRateTimer("process-watch", daemon = true, initialDelay = 5_000, period = 15_000) {
        store.checkProcesses { pid -> ProcessHandle.of(pid).map { it.isAlive }.orElse(false) }
    }
    println("agent-deck: http://$host:$port, watching $root, access code in $data/token")
    embeddedServer(Netty, port = port, host = host) { deckModule(store, folders, root.name, token) }.start(wait = true)
    watcher.cancel()
}

private fun loadToken(file: File): String {
    if (!file.exists()) {
        file.parentFile.mkdirs()
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val random = SecureRandom()
        Files.createFile(file.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        file.writeText((1..24).map { alphabet[random.nextInt(alphabet.length)] }.joinToString(""))
    }
    return file.readText().trim().also { require(it.length >= 16) { "Invalid access code in $file" } }
}

fun Application.deckModule(
    store: Store, folders: Folders, rootName: String, token: String,
    clock: () -> Long = System::currentTimeMillis,
) {
    install(ContentNegotiation) { json(DeckJson) }
    install(Authentication) {
        bearer {
            authenticate { given ->
                if (MessageDigest.isEqual(given.token.toByteArray(), token.toByteArray())) UserIdPrincipal("owner") else null
            }
        }
    }
    routing {
        get(ApiPaths.HEALTH) { call.respondText("ok") }
        authenticate {
            get(ApiPaths.DECK) {
                val now = clock()
                val agents = store.agents(now)
                call.respond(DeckSnapshot(now, rootName, folders.tree(agents.map { it.folder }.toSet()), agents))
            }
            post(ApiPaths.EVENTS) {
                store.apply(call.receive<HookEvent>())
                call.respond(HttpStatusCode.NoContent)
            }
            post("${ApiPaths.AGENTS}/{id}/seen") {
                val found = store.markSeen(call.parameters["id"]!!)
                call.respond(if (found) HttpStatusCode.NoContent else HttpStatusCode.NotFound)
            }
        }
    }
}
