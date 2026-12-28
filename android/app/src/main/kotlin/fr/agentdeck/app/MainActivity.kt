package fr.agentdeck.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val sessions = SessionStore(applicationContext)
        val api = Api()
        setContent {
            DeckTheme {
                Surface {
                    val session by sessions.state.collectAsState()
                    when (session) {
                        null -> ConnectScreen(sessions.lastServerUrl, api, sessions::save)
                        else -> DeckScreen(session!!, api, sessions::clear)
                    }
                }
            }
        }
    }
}
