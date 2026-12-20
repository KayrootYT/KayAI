package com.kayai.assistant

/** Deterministic allow-list parser for app-launch requests; it never executes an action. */
internal data class InstalledAppTarget(val label: String, val packageName: String)

internal object PhoneActionCommandRouter {
    internal data class Match(val targets: List<InstalledAppTarget>, val message: String)

    fun resolve(command: String, installedApps: List<InstalledAppTarget>): Match {
        val normalized = command.trim().lowercase()
            .replace(Regex("[.!?]+$"), "")
            .replace(Regex("\\s+"), " ")
        val prefixes = listOf("open ", "launch ", "start ", "kholo ", "chalao ", "app kholo ", "app chalao ")
        val suffixes = listOf(" kholo", " chalao", " open karo", " start karo")
        val appQuery = when {
            prefixes.any { normalized.startsWith(it) } -> {
                val prefix = prefixes.first { normalized.startsWith(it) }
                normalized.removePrefix(prefix).trim()
            }
            suffixes.any { normalized.endsWith(it) } -> {
                val suffix = suffixes.first { normalized.endsWith(it) }
                normalized.removeSuffix(suffix).trim()
            }
            else -> return Match(emptyList(), "Command not recognized. Try: “Open WhatsApp” or “WhatsApp kholo”.")
        }.removePrefix("the ").removeSuffix(" app").trim()

        if (appQuery.isBlank()) return Match(emptyList(), "Tell me which installed app to open.")
        val exact = installedApps.filter { it.label.trim().equals(appQuery, ignoreCase = true) }
        val matches = if (exact.isNotEmpty()) exact else installedApps.filter {
            it.label.contains(appQuery, ignoreCase = true) || appQuery.contains(it.label, ignoreCase = true)
        }
        return when (matches.size) {
            0 -> Match(emptyList(), "No installed app matched “$appQuery”.")
            1 -> Match(matches, "Ready to open \${matches.first().label}. Confirm before launching.")
            else -> Match(matches.take(8), "More than one app matched “$appQuery”. Choose the correct app.")
        }
    }
}
