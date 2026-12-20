package dev.andikune.iowindowstv

/** Logical dimensions for launcher panels, converted to pixels by MainActivity.dp(). */
internal object LauncherPanelLayout {
    data class PanelSize(val widthDp: Int, val heightDp: Int, val rightMarginDp: Int, val bottomMarginDp: Int)

    val notificationCenter = PanelSize(
        widthDp = 390,
        heightDp = 570,
        rightMarginDp = 90,
        bottomMarginDp = 88
    )
}
