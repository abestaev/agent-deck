package fr.agentdeck.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import fr.agentdeck.shared.AgentState

object Ink {
    val background = Color(0xFF12151B)
    val text = Color(0xFFECEAE5)
    val soft = Color(0xFF98A0AD)
    val panel = Color(0xFF1B2029)
    val line = Color(0xFF333B49)
    val alert = Color(0xFFE8ABA1)
}

class TileColors(val fill: Color, val text: Color, val accent: Color)

private val working = TileColors(Color(0xFF242C39), Color(0xFFDFE3EA), Color(0xFFA3B5D2))
private val waiting = TileColors(Color(0xFFD98F68), Color(0xFF23110A), Color(0xFF4D210F))
private val done = TileColors(Color(0xFFECE8DF), Color(0xFF171A20), Color(0xFF171A20))
private val failed = TileColors(Color(0xFF2E2226), Ink.alert, Ink.alert)
private val seen = TileColors(Color(0xFF161A22), Color(0xFF828A97), Color(0xFF828A97))

val AgentState.colors: TileColors
    get() = when (this) {
        AgentState.WORKING -> working
        AgentState.WAITING -> waiting
        AgentState.DONE -> done
        AgentState.FAILED -> failed
        AgentState.SEEN -> seen
    }

val AgentState.label: String
    get() = when (this) {
        AgentState.WORKING -> "Working"
        AgentState.WAITING -> "Needs you"
        AgentState.DONE -> "Ready"
        AgentState.FAILED -> "Stopped"
        AgentState.SEEN -> "Seen"
    }

@OptIn(ExperimentalTextApi::class)
private fun geist(weight: FontWeight) =
    Font(R.font.geist, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

val Geist = FontFamily(geist(FontWeight.Normal), geist(FontWeight.Medium), geist(FontWeight.SemiBold))

private fun TextStyle.geist() = copy(fontFamily = Geist, letterSpacing = 0.sp)

private val typography = Typography().run {
    copy(
        headlineMedium = headlineMedium.geist().copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.geist(),
        bodyLarge = bodyLarge.geist(),
        bodyMedium = bodyMedium.geist(),
        bodySmall = bodySmall.geist(),
        labelLarge = labelLarge.geist(),
        labelMedium = labelMedium.geist(),
    )
}

private val scheme = darkColorScheme(
    primary = Ink.text, onPrimary = Ink.background,
    background = Ink.background, onBackground = Ink.text,
    surface = Ink.background, onSurface = Ink.text,
    onSurfaceVariant = Ink.soft, outline = Ink.line, error = Ink.alert,
)

@Composable
fun DeckTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
