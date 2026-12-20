package dev.andikune.iowindowstv

/** Normalized notification data rendered by Notification Center. */
internal data class NotificationEntry(
    val display: String,
    val packageName: String,
    val key: String
)
