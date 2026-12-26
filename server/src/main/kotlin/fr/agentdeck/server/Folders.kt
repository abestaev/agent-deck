package fr.agentdeck.server

import fr.agentdeck.shared.Folder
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

    @Volatile private var cache: Pair<Long, List<Folder>> = 0L to emptyList()

    fun tree(used: Set<String>, now: Long = System.currentTimeMillis()): List<Folder> {
        if (now - cache.first > 60_000) cache = now to scan()
        val known = cache.second.associateBy { it.path }
        val paths = (known.keys + used).filter { it.isNotEmpty() }
            .flatMap { p -> p.split('/').runningReduce { a, b -> "$a/$b" } }
        return paths.toSortedSet(String.CASE_INSENSITIVE_ORDER).map { p -> known[p] ?: Folder(p, p.substringAfterLast('/')) }
    }

    private fun scan(): List<Folder> {
        fun dirs(d: File) = d.listFiles { f -> f.isDirectory && !f.name.startsWith(".") && f.name != "node_modules" }.orEmpty().toList()
        return dirs(root).flatMap { d -> if (isRepo(d)) listOf(d) else dirs(d).filter(::isRepo) }
            .map { Folder(it.relativeTo(root).path, it.name, githubRepo(it)) }
    }

    private fun isRepo(d: File) = File(d, ".git").exists()

    private fun githubRepo(repo: File): String? {
        val config = File(repo, ".git/config").takeIf { it.isFile } ?: return null
        return Regex("""url\s*=\s*\S*github\.com[:/]([\w.-]+/[\w.-]+)""").find(config.readText())
            ?.groupValues?.get(1)?.removeSuffix(".git")
    }
}
