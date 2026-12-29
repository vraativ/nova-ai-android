package com.novaai.assistant.control

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.novaai.assistant.automation.CrossScriptMatcher
import com.novaai.assistant.automation.MatchOutcome
import com.novaai.assistant.core.ScreenNodeInfo

/**
 * Dynamically launches any installed Android app using CrossScriptMatcher (Hindi Devanagari <-> English).
 * Zero hardcoded app package lists! Requires <queries> MAIN/LAUNCHER in AndroidManifest.xml.
 */
class AppLauncher(private val context: Context) {
    private val pm: PackageManager = context.applicationContext.packageManager

    fun listInstalledApps(): List<Pair<String, String>> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, 0)
        return resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isEmpty() || pkg == context.packageName) null else label to pkg
        }.distinctBy { it.second }.sortedBy { it.first.lowercase() }
    }

    fun openAppByName(spokenName: String): String {
        val query = spokenName.trim()
        if (query.isEmpty()) return "Kaun sa app kholna hai?"
        val apps = listInstalledApps()
        if (apps.isEmpty()) return "Installed apps list nahi mil payi."

        val nodes = apps.mapIndexed { idx, (label, pkg) ->
            ScreenNodeInfo(
                number = idx + 1,
                label = label,
                className = pkg,
                clickable = true,
                left = 0,
                top = 0,
                right = 100,
                bottom = 100,
                viewId = pkg
            )
        }

        val matched = when (val result = CrossScriptMatcher.match(query, nodes)) {
            is MatchOutcome.Exact -> result.node
            is MatchOutcome.Ambiguous -> result.candidates.firstOrNull()
            is MatchOutcome.NotFound -> {
                // Loose contains fallback
                nodes.firstOrNull {
                    it.label.contains(query, ignoreCase = true) ||
                        it.viewId.contains(query.replace(" ", ""), ignoreCase = true)
                }
            }
        } ?: return "'$query' naam ka koi app phone mein nahi mila."

        val launchIntent = pm.getLaunchIntentForPackage(matched.viewId)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        } ?: return "${matched.label} launch nahi ho paya."

        return runCatching {
            context.applicationContext.startActivity(launchIntent)
            "${matched.label} khol diya hai."
        }.getOrElse { "${matched.label} kholne mein error: ${it.message}" }
    }
}
