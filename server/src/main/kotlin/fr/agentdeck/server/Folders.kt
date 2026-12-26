package fr.agentdeck.server

import java.io.File

class Folders(private val root: File) {
    fun folderOf(cwd: String): String? {
        val path = File(cwd.substringBefore("/.claude/worktrees/")).toPath().normalize()
        val base = root.toPath().normalize()
        if (!path.startsWith(base)) return null
        val relative = base.relativize(path).toString()
        if (relative.isEmpty()) return ""

        val parts = relative.split('/')
        for (n in 1..parts.size) {
            val candidate = parts.take(n).joinToString("/")
            if (File(root, "$candidate/.git").exists()) return candidate
        }
        return parts.take(2).joinToString("/")
    }
}
