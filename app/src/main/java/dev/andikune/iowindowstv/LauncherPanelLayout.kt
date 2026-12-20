package dev.andikune.iowindowstv

/** Centralized logical geometry for the launcher surfaces. */
internal object LauncherPanelLayout {
    data class PanelSize(
        val widthDp: Int,
        val heightDp: Int,
        val rightMarginDp: Int,
        val bottomMarginDp: Int
    ) {
        fun widthWithin(availableWidthDp: Int): Int = minOf(widthDp, availableWidthDp.coerceAtLeast(1))
        fun heightWithin(availableHeightDp: Int): Int =
            if (heightDp < 0) heightDp else minOf(heightDp, availableHeightDp.coerceAtLeast(1))
    }

    val startMenu = PanelSize(
        widthDp = 640,
        heightDp = 620,
        rightMarginDp = 0,
        bottomMarginDp = 56
    )

    val quickSettings = PanelSize(
        widthDp = 350,
        heightDp = -2,
        rightMarginDp = 12,
        bottomMarginDp = 56
    )

    val notificationCenter = PanelSize(
        widthDp = 390,
        heightDp = 560,
        rightMarginDp = 12,
        bottomMarginDp = 56
    )

    const val START_MENU_HORIZONTAL_MARGIN_DP = 28
    const val PANEL_VERTICAL_MARGIN_DP = 78
}
