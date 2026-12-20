package com.kayai.assistant

/** Deterministic allow-list parser for explicit app-launch requests; it never executes an action. */
internal data class InstalledAppTarget(val label: String, val packageName: String)

internal object PhoneActionCommandRouter {
    internal data class Match(
        val targets: List<InstalledAppTarget>,
        val message: String,
        val recognized: Boolean = true
    )

    fun resolve(command: String, installedApps: List<InstalledAppTarget>): Match {
        val normalized = command.trim().lowercase()
            .replace(Regex("[.!?,]+$"), "")
            .replace(Regex("\\s+"), " ")
        val prefixes = listOf(
            "please open ", "can you open ", "could you open ", "open ", "launch ", "start ",
            "app kholo ", "app khol do ", "kholo ", "khol do ", "chalao ", "chala do ",
            "mujhe ", "mere liye "
        )
        val suffixes = listOf(
            " open karo", " kholo", " khol do", " kholna", " chalao", " chala do",
            " open kar do", " start karo", " launch karo"
        )
        var appQuery = when {
            prefixes.any { normalized.startsWith(it) } -> {
                val prefix = prefixes.first { normalized.startsWith(it) }
                normalized.removePrefix(prefix).trim()
            }
            suffixes.any { normalized.endsWith(it) } -> {
                val suffix = suffixes.first { normalized.endsWith(it) }
                normalized.removeSuffix(suffix).trim()
            }
            else -> return Match(emptyList(), "", recognized = false)
        }
        appQuery = appQuery
            .removePrefix("the ")
            .removePrefix("app ")
            .removeSuffix(" application")
            .removeSuffix(" app")
            .trim()
        if (appQuery.isBlank()) return Match(emptyList(), "Tell me which app to open.")

        val exact = installedApps.filter { it.label.trim().equals(appQuery, ignoreCase = true) }
        val matches = if (exact.isNotEmpty()) exact else installedApps.filter {
            it.label.contains(appQuery, ignoreCase = true) || appQuery.contains(it.label, ignoreCase = true)
        }
        return when (matches.size) {
            0 -> Match(emptyList(), "I couldn't find an installed app named $appQuery.")
            1 -> Match(matches, "Opening ${matches.first().label}.")
            else -> Match(matches.take(8), "I found multiple apps matching $appQuery.")
        }
    }
}
