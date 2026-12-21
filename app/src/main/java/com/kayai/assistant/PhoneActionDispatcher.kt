package com.kayai.assistant

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.provider.AlarmClock
import android.content.pm.PackageManager

internal data class PhoneCommandResult(
    val handled: Boolean,
    val message: String,
    val opened: Boolean = false
)

/** Routes explicit spoken/text commands to safe Android launch intents only. */
internal object PhoneActionDispatcher {
    fun execute(context: Context, command: String): PhoneCommandResult {
        val normalized = command.lowercase().trim().replace(Regex("[.!?,]+$"), "").replace(Regex("\\s+"), " ")
        val systemIntent = when {
            normalized in listOf("call", "dialer kholo", "dialer khol do", "phone kholo", "phone khol do", "कॉल खोलो", "फोन खोलो") ->
                Intent(Intent.ACTION_DIAL)
            normalized in listOf("alarm kholo", "alarm khol do", "show alarms", "alarms kholo", "अलार्म खोलो") ->
                Intent(AlarmClock.ACTION_SHOW_ALARMS)
            normalized in listOf("open settings", "settings kholo", "settings khol do", "phone settings kholo", "फोन की सेटिंग खोलो") ->
                Intent(Settings.ACTION_SETTINGS)
            normalized in listOf("open wifi settings", "wifi settings kholo", "वाईफाई सेटिंग खोलो") ->
                Intent(Settings.ACTION_WIFI_SETTINGS)
            normalized in listOf("open bluetooth settings", "bluetooth settings kholo", "ब्लूटूथ सेटिंग खोलो") ->
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            else -> null
        }
        if (systemIntent != null) {
            return runCatching {
                systemIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(systemIntent)
                PhoneCommandResult(true, "Opening Settings.", true)
            }.getOrElse { PhoneCommandResult(true, "I couldn't open Android Settings: " + (it.message ?: "unavailable")) }
        }

        val apps = runCatching {
            val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(query, PackageManager.MATCH_ALL)
                .mapNotNull { info ->
                    val activity = info.activityInfo ?: return@mapNotNull null
                    InstalledAppTarget(info.loadLabel(context.packageManager).toString(), activity.packageName)
                }
                .distinctBy { it.packageName }
        }.getOrDefault(emptyList())
        val match = PhoneActionCommandRouter.resolve(command, apps)
        if (!match.recognized) return PhoneCommandResult(false, match.message)
        if (match.targets.isEmpty()) return PhoneCommandResult(true, match.message)
        if (match.targets.size > 1) {
            return PhoneCommandResult(true, "I found more than one matching app: " +
                match.targets.joinToString(", ") { it.label } + ". Please say the full app name.")
        }
        val target = match.targets.single()
        return runCatching {
            val launch = context.packageManager.getLaunchIntentForPackage(target.packageName)
                ?: throw IllegalStateException("Android did not provide a launch action for " + target.label)
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            PhoneCommandResult(true, "Opening " + target.label + ".", true)
        }.getOrElse { PhoneCommandResult(true, "I couldn't open " + target.label + ": " + (it.message ?: "app unavailable")) }
    }
}
