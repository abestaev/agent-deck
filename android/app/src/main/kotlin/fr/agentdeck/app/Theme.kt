package fr.agentdeck.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun DeckTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFFF3F1EC), onPrimary = Color(0xFF111111),
        background = Color(0xFF111111), onBackground = Color(0xFFF3F1EC),
        surface = Color(0xFF111111), onSurface = Color(0xFFF3F1EC),
        onSurfaceVariant = Color(0xFFA8A6A1), outline = Color(0xFF4A4A48),
    ) else lightColorScheme(
        primary = Color(0xFF111111), onPrimary = Color.White,
        background = Color.White, onBackground = Color(0xFF111111),
        surface = Color.White, onSurface = Color(0xFF111111),
        onSurfaceVariant = Color(0xFF5F5F5F), outline = Color(0xFFCFCFCF),
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
