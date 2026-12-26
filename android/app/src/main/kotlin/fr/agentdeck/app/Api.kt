package fr.agentdeck.app

import fr.agentdeck.shared.ApiPaths
import fr.agentdeck.shared.DeckJson
import fr.agentdeck.shared.DeckSnapshot
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import java.io.IOException

class WrongCodeException : Exception()

class Api {
    private val http = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(DeckJson) }
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            requestTimeoutMillis = 8_000
        }
    }

    suspend fun deck(s: Session): DeckSnapshot {
        val res = http.get(s.serverUrl + ApiPaths.DECK) { bearerAuth(s.token) }
        if (res.status == HttpStatusCode.Unauthorized) throw WrongCodeException()
        if (!res.status.isSuccess()) throw IOException("HTTP ${res.status.value}")
        return res.body()
    }

    suspend fun markSeen(s: Session, agentId: String) {
        http.post("${s.serverUrl}${ApiPaths.AGENTS}/$agentId/seen") { bearerAuth(s.token) }
    }
}
