package dev.andikune.iowindowstv

internal object DesktopWidgetCatalog {
    data class Widget(val id: String, val label: String)

    val items = listOf(
        Widget("clock", "Jam"),
        Widget("calendar", "Kalender"),
        Widget("device", "Informasi perangkat"),
        Widget("settings", "Pintasan pengaturan")
    )

    val defaults = listOf("clock", "calendar", "settings")

    fun sanitize(ids: List<String>): List<String> {
        val allowed = items.map { it.id }.toSet()
        return ids.distinct().filter { it in allowed }
    }
}
