package dev.andikune.iowindowstv

/**
 * Pure rules for requesting Android freeform windows. The system still owns
 * the actual window surface and may reject a launch on vendor-specific builds.
 */
internal object DesktopWindowPolicy {
    data class WindowBounds(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    )

    fun canLaunchInFreeform(
        apiLevel: Int,
        deviceSupportsFreeform: Boolean,
        activityIsResizable: Boolean
    ): Boolean = apiLevel >= 24 && deviceSupportsFreeform && activityIsResizable

    fun windowBounds(displayWidth: Int, displayHeight: Int): WindowBounds? {
        if (displayWidth <= 0 || displayHeight <= 0) return null
        val horizontalInset = (displayWidth * 0.08f).toInt()
        val verticalInset = (displayHeight * 0.08f).toInt()
        val left = horizontalInset
        val top = verticalInset
        val right = displayWidth - horizontalInset
        val bottom = displayHeight - verticalInset
        if (right <= left || bottom <= top) return null
        return WindowBounds(left, top, right, bottom)
    }
}
