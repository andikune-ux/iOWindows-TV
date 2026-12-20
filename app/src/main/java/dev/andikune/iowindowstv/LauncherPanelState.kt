package dev.andikune.iowindowstv

/** State transitions for Start, Quick Settings and Notification Center. */
internal object LauncherPanelState {
    const val CLOSED = 0
    const val START = 1
    const val QUICK_SETTINGS = 2
    const val NOTIFICATIONS = 3

    fun toggle(current: Int, requested: Int): Int {
        if (requested !in START..NOTIFICATIONS) return current
        return if (current == requested) CLOSED else requested
    }

    fun isVisible(panel: Int, activePanel: Int): Boolean =
        panel in START..NOTIFICATIONS && panel == activePanel
}
