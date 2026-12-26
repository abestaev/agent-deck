package fr.agentdeck.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

fun normalizeUrl(input: String): String {
    val trimmed = input.trim().trimEnd('/')
    return if ("://" in trimmed) trimmed else "http://$trimmed"
}

@Composable
fun ConnectScreen(initialUrl: String, api: Api, onConnected: (Session) -> Unit) {
    var url by remember { mutableStateOf(initialUrl) }
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Agent Deck", style = MaterialTheme.typography.headlineMedium)
        Text("Connecte le téléphone à ton PC.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            url, { url = it; error = null }, Modifier.fillMaxWidth(),
            label = { Text("Adresse du PC") }, placeholder = { Text("192.168.1.20:8790") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        OutlinedTextField(
            code, { code = it; error = null }, Modifier.fillMaxWidth(),
            label = { Text("Code d'accès") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                if (url.isBlank() || code.isBlank()) { error = "Remplis l'adresse et le code."; return@Button }
                val session = Session(normalizeUrl(url), code.trim())
                busy = true
                scope.launch {
                    try {
                        api.deck(session)
                        onConnected(session)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: WrongCodeException) {
                        error = "Code d'accès refusé."
                    } catch (e: Exception) {
                        error = "PC injoignable. Vérifie l'adresse et que le serveur tourne."
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(if (busy) "Connexion…" else "Se connecter") }
    }
}
