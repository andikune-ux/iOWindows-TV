package dev.andikune.iowindowstv

import android.content.ComponentName
import android.graphics.drawable.Drawable
import java.util.Locale

internal data class LauncherAppEntry(
    val label: String,
    val pkg: String,
    val icon: Drawable,
    val component: ComponentName
)

/** Pure catalog operations shared by app discovery and Start Menu search. */
internal object LauncherAppCatalog {
    fun sorted(entries: List<LauncherAppEntry>, locale: Locale): List<LauncherAppEntry> =
        entries.sortedWith(compareBy<LauncherAppEntry> { it.label.lowercase(locale) })

    fun matching(entries: List<LauncherAppEntry>, query: String): List<LauncherAppEntry> {
        val normalized = query.trim()
        if (normalized.isEmpty()) return entries
        return entries.filter { it.label.contains(normalized, ignoreCase = true) }
    }

    fun matchesLabel(label: String, query: String): Boolean =
        query.isBlank() || label.contains(query.trim(), ignoreCase = true)

    fun sortedLabels(labels: List<String>, locale: Locale): List<String> =
        labels.sortedBy { it.lowercase(locale) }
}
