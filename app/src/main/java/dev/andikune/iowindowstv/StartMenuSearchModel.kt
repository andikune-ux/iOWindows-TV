package dev.andikune.iowindowstv

import android.provider.Settings

/** Searchable system destinations shown alongside installed apps in Start Menu. */
internal object StartMenuSearchModel {
    private val actions = listOf(
        "Pengaturan Android" to Settings.ACTION_SETTINGS,
        "Wi-Fi" to Settings.ACTION_WIFI_SETTINGS,
        "Bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
        "Tampilan dan resolusi" to Settings.ACTION_DISPLAY_SETTINGS,
        "Suara" to Settings.ACTION_SOUND_SETTINGS,
        "Aksesibilitas" to Settings.ACTION_ACCESSIBILITY_SETTINGS,
        "Aplikasi terpasang" to Settings.ACTION_APPLICATION_SETTINGS,
        "Baterai dan daya" to Settings.ACTION_BATTERY_SAVER_SETTINGS,
        "Akses notifikasi" to Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
    )

    fun matchingActions(query: String): List<Pair<String, String>> {
        val normalized = query.trim()
        if (normalized.isEmpty()) return emptyList()
        return actions.filter { (label, _) -> label.contains(normalized, ignoreCase = true) }
    }
}
