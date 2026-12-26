package fr.agentdeck.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri

const val CLAUDE_CODE_URL = "https://claude.ai/code"
private const val CLAUDE_PACKAGE = "com.anthropic.claude"

fun newChatUrl(githubRepo: String?): String =
    if (githubRepo == null) "$CLAUDE_CODE_URL/new" else "$CLAUDE_CODE_URL/new?repo=$githubRepo"

fun openClaude(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri())
    try {
        context.startActivity(Intent(intent).setPackage(CLAUDE_PACKAGE))
    } catch (e: ActivityNotFoundException) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "No app can open this chat", Toast.LENGTH_LONG).show()
        }
    }
}
