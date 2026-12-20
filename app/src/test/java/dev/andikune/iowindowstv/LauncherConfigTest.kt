package dev.andikune.iowindowstv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherConfigTest {
    @Test
    fun freeformLaunchRequiresAndroidNDeviceSupportAndResizableActivity() {
        assertTrue(DesktopWindowPolicy.canLaunchInFreeform(24, true, true))
        assertFalse(DesktopWindowPolicy.canLaunchInFreeform(23, true, true))
        assertFalse(DesktopWindowPolicy.canLaunchInFreeform(35, false, true))
        assertFalse(DesktopWindowPolicy.canLaunchInFreeform(35, true, false))
    }

    @Test
    fun freeformWindowBoundsStayCenteredAndInsideDisplay() {
        assertEquals(
            DesktopWindowPolicy.WindowBounds(153, 86, 1766, 994),
            DesktopWindowPolicy.windowBounds(1920, 1080)
        )
        assertEquals(null, DesktopWindowPolicy.windowBounds(0, 1080))
        assertEquals(null, DesktopWindowPolicy.windowBounds(1920, 0))
    }

    @Test
    fun fileManagerAcceptsSafeNamesAndRejectsInvalidPathNames() {
        assertTrue(WindowsFileManagerRules.isValidName("Dokumen"))
        assertTrue(WindowsFileManagerRules.isValidName("Foto liburan 2026"))
        assertFalse(WindowsFileManagerRules.isValidName(""))
        assertFalse(WindowsFileManagerRules.isValidName("   "))
        assertFalse(WindowsFileManagerRules.isValidName("."))
        assertFalse(WindowsFileManagerRules.isValidName(".."))
        assertFalse(WindowsFileManagerRules.isValidName("../Dokumen"))
        assertFalse(WindowsFileManagerRules.isValidName("folder/nested"))
        assertFalse(WindowsFileManagerRules.isValidName("folder\\nested"))
        assertFalse(WindowsFileManagerRules.isValidName("x".repeat(256)))
    }

    @Test
    fun calendarGridStartsOnMondayAndMarksTodayAndSelection() {
        val month = java.util.Calendar.getInstance().apply {
            clear()
            set(2026, java.util.Calendar.DECEMBER, 15)
        }
        val today = java.util.Calendar.getInstance().apply {
            clear()
            set(2026, java.util.Calendar.DECEMBER, 20)
        }
        val selected = java.util.Calendar.getInstance().apply {
            clear()
            set(2026, java.util.Calendar.DECEMBER, 25)
        }.timeInMillis

        val cells = CalendarGridModel.cells(month, today, selected)

        assertEquals(null, cells.first().day)
        assertEquals(20, cells.first { it.day == 20 }.day)
        assertTrue(cells.first { it.day == 20 }.isToday)
        assertTrue(cells.first { it.day == 25 }.isSelected)
        assertFalse(cells.first { it.day == 19 }.isToday)
    }

    @Test
    fun calendarGridHandlesMonthsWithDifferentLengthsAndFirstWeekdays() {
        val february2026 = java.util.Calendar.getInstance().apply {
            clear()
            set(2026, java.util.Calendar.FEBRUARY, 1)
        }
        val cells = CalendarGridModel.cells(february2026, february2026, null)

        assertEquals(28, cells.count { it.day != null })
        assertEquals(1, cells.first { it.day != null }.day)
        assertEquals(6, cells.count { it.day == null })
    }

    @Test
    fun wallpaperSamplingUsesPowerOfTwoAndRespectsBounds() {
        assertEquals(1, WallpaperAssetLoader.sampleSize(1280, 720, 1920, 1080))
        assertEquals(2, WallpaperAssetLoader.sampleSize(3840, 2160, 1920, 1080))
        assertEquals(4, WallpaperAssetLoader.sampleSize(7680, 4320, 1920, 1080))
        assertEquals(1, WallpaperAssetLoader.sampleSize(0, 0, 1920, 1080))
    }

    @Test
    fun clockTemplatesKeepExpectedLineBreaksAndClampUnknownIndexes() {
        val date = java.util.Date(0)
        val singleLine = DesktopWidgetFormatter.clockText(0, date)
        val fullDateWithSeconds = DesktopWidgetFormatter.clockText(1, date)
        val fullDateWithMinutes = DesktopWidgetFormatter.clockText(2, date)
        val timeFirst = DesktopWidgetFormatter.clockText(3, date)
        val compact = DesktopWidgetFormatter.clockText(4, date)
        val amPm = DesktopWidgetFormatter.clockText(5, date)
        assertFalse(singleLine.contains("\n"))
        assertTrue(fullDateWithSeconds.contains("\n"))
        assertTrue(fullDateWithMinutes.contains("\n"))
        assertTrue(timeFirst.indexOf("\n") in 1 until timeFirst.length - 1)
        assertFalse(compact.contains("\n"))
        assertTrue(amPm.contains("\n"))
        assertEquals(singleLine, DesktopWidgetFormatter.clockText(-1, date))
        assertEquals(amPm, DesktopWidgetFormatter.clockText(99, date))
    }

    @Test
    fun responsiveScaleStaysWithinReadableBounds() {
        assertEquals(1f, LauncherState.responsiveScale(960f, 540f), 0.001f)
        assertEquals(1.25f, LauncherState.responsiveScale(1920f, 1080f), 0.001f)
        assertEquals(0.8f, LauncherState.responsiveScale(640f, 360f), 0.001f)
        assertEquals(0.8f, LauncherState.responsiveScale(720f, 480f), 0.001f)
    }

    @Test
    fun widgetMovementNeverLeavesTheAvailableDesktopBounds() {
        assertEquals(LauncherState.WidgetPosition(0f, 0f), LauncherState.clampWidgetPosition(-30f, -12f, 400, 250))
        assertEquals(LauncherState.WidgetPosition(400f, 250f), LauncherState.clampWidgetPosition(500f, 300f, 400, 250))
        assertEquals(LauncherState.WidgetPosition(125f, 75f), LauncherState.clampWidgetPosition(125f, 75f, 400, 250))
    }

    @Test
    fun widgetResizeRespectsMinimumAndMaximumDimensions() {
        assertEquals(LauncherState.WidgetSize(180, 76), LauncherState.resizeWidget(200, 100, -100, -100, 360))
        assertEquals(LauncherState.WidgetSize(360, 300), LauncherState.resizeWidget(300, 250, 100, 100, 360))
        assertEquals(LauncherState.WidgetSize(266, 104), LauncherState.resizeWidget(266, 104, 0, 0, 390))
    }

    @Test
    fun launcherActivitiesKeepDistinctComponentsAndRemoveDuplicateQueries() {
        val queried = listOf(
            "com.example/.TvHome",
            "com.example/.TvHome",
            "com.example/.Settings",
            "com.other/.Main"
        )
        assertEquals(
            listOf("com.example/.TvHome", "com.example/.Settings", "com.other/.Main"),
            LauncherState.uniqueActivitiesByComponent(queried) { it }
        )
    }

    @Test
    fun textSizesFollowResponsiveUiScale() {
        assertEquals(12f, LauncherState.scaledTextSize(10f, 1.2f), 0.001f)
        assertEquals(8f, LauncherState.scaledTextSize(10f, 0.8f), 0.001f)
        assertEquals(10f, LauncherState.scaledTextSize(10f, 1f), 0.001f)
    }

    @Test
    fun pinningAnAppAddsItWithoutChangingTheOriginalSet() {
        val original = linkedSetOf("tv.netflix")
        val updated = LauncherState.togglePinned(original, "tv.youtube")
        assertEquals(listOf("tv.netflix", "tv.youtube"), updated.toList())
        assertEquals(listOf("tv.netflix"), original.toList())
    }

    @Test
    fun togglingAnExistingPinRemovesIt() {
        val updated = LauncherState.togglePinned(setOf("tv.netflix"), "tv.netflix")
        assertTrue(updated.isEmpty())
    }

    @Test
    fun movingPinnedAppsChangesOnlyTheirOrder() {
        val original = linkedSetOf("a", "b", "c")
        val moved = LauncherState.movePinned(original, "b", -1)
        assertEquals(listOf("b", "a", "c"), moved.toList())
        assertEquals(listOf("a", "b", "c"), original.toList())
        assertEquals(original.toList(), LauncherState.movePinned(original, "a", -1).toList())
    }

    @Test
    fun searchIsCaseInsensitiveAndIgnoresBlankQuery() {
        val labels = listOf("Netflix", "YouTube", "Prime Video")
        assertEquals(listOf("Netflix"), LauncherState.filterLabels(labels, "NET"))
        assertEquals(labels, LauncherState.filterLabels(labels, "  "))
    }

    @Test
    fun appCatalogSearchMatchesLabelsWithoutCaseSensitivity() {
        assertTrue(LauncherAppCatalog.matchesLabel("YouTube", "tube"))
        assertTrue(LauncherAppCatalog.matchesLabel("YouTube", "  "))
        assertFalse(LauncherAppCatalog.matchesLabel("YouTube", "netflix"))
    }

    @Test
    fun appCatalogSortsLabelsUsingRequestedLocale() {
        val labels = listOf("YouTube", "Netflix", "Amazon")
        assertEquals(listOf("Amazon", "Netflix", "YouTube"), LauncherAppCatalog.sortedLabels(labels, java.util.Locale.US))
    }

    @Test
    fun panelProfilesKeepExpectedDimensionsAndAnchors() {
        val start = LauncherPanelLayout.startMenu
        assertEquals(640, start.widthDp)
        assertEquals(620, start.heightDp)
        assertEquals(56, start.bottomMarginDp)

        val quick = LauncherPanelLayout.quickSettings
        assertEquals(350, quick.widthDp)
        assertEquals(-2, quick.heightDp)
        assertEquals(12, quick.rightMarginDp)
        assertEquals(56, quick.bottomMarginDp)

        val notifications = LauncherPanelLayout.notificationCenter
        assertEquals(390, notifications.widthDp)
        assertEquals(560, notifications.heightDp)
        assertEquals(12, notifications.rightMarginDp)
        assertEquals(56, notifications.bottomMarginDp)
    }

    @Test
    fun panelProfilesClampToSmallDisplaysWithoutInvalidDimensions() {
        assertEquals(320, LauncherPanelLayout.startMenu.widthWithin(320))
        assertEquals(1, LauncherPanelLayout.quickSettings.widthWithin(0))
        assertEquals(240, LauncherPanelLayout.notificationCenter.heightWithin(240))
        assertEquals(-2, LauncherPanelLayout.quickSettings.heightWithin(240))
    }

    @Test
    fun launcherPanelStateOpensSwitchesAndClosesPanels() {
        assertEquals(LauncherPanelState.START, LauncherPanelState.toggle(LauncherPanelState.CLOSED, LauncherPanelState.START))
        assertEquals(LauncherPanelState.QUICK_SETTINGS, LauncherPanelState.toggle(LauncherPanelState.START, LauncherPanelState.QUICK_SETTINGS))
        assertEquals(LauncherPanelState.CLOSED, LauncherPanelState.toggle(LauncherPanelState.QUICK_SETTINGS, LauncherPanelState.QUICK_SETTINGS))
    }

    @Test
    fun launcherPanelVisibilityAllowsOnlyTheActiveKnownPanel() {
        assertTrue(LauncherPanelState.isVisible(LauncherPanelState.START, LauncherPanelState.START))
        assertFalse(LauncherPanelState.isVisible(LauncherPanelState.QUICK_SETTINGS, LauncherPanelState.START))
        assertFalse(LauncherPanelState.isVisible(99, LauncherPanelState.START))
        assertFalse(LauncherPanelState.isVisible(LauncherPanelState.START, 99))
    }

    @Test
    fun launcherPanelStateIgnoresUnknownPanelIds() {
        assertEquals(LauncherPanelState.START, LauncherPanelState.toggle(LauncherPanelState.START, 99))
    }

    @Test
    fun startMenuSearchActionsIgnoreCaseAndTrimQuery() {
        val wifi = StartMenuSearchModel.matchingActions("  wi-fi ")
        assertEquals(1, wifi.size)
        assertEquals("Wi-Fi", wifi.single().first)
    }

    @Test
    fun startMenuSearchActionsReturnNothingForBlankOrUnknownQuery() {
        assertTrue(StartMenuSearchModel.matchingActions("   ").isEmpty())
        assertTrue(StartMenuSearchModel.matchingActions("not a setting").isEmpty())
    }

    @Test
    fun recentAppsMoveToTheEndAndRespectTheLimit() {
        val updated = LauncherState.appendRecent(linkedSetOf("a", "b", "c"), "a", 3)
        assertEquals(listOf("b", "c", "a"), updated.toList())
        val limited = LauncherState.appendRecent(updated, "d", 3)
        assertEquals(listOf("c", "a", "d"), limited.toList())
        assertFalse(limited.contains("b"))
    }

    @Test
    fun tvLandscapeResolutionProfilesKeepScaleBounded() {
        assertEquals(1.25f, LauncherState.responsiveScale(1280f, 720f), 0.001f)
        assertEquals(1.25f, LauncherState.responsiveScale(1920f, 1080f), 0.001f)
        assertEquals(1.25f, LauncherState.responsiveScale(3840f, 2160f), 0.001f)
        assertEquals(0.8889f, LauncherState.responsiveScale(854f, 480f), 0.001f)
    }

    @Test
    fun desktopWidgetSelectionRejectsUnknownIdsAndDuplicates() {
        assertEquals(listOf("clock", "device"), DesktopWidgetCatalog.sanitize(listOf("clock", "unknown", "clock", "device")))
    }

    @Test
    fun desktopWidgetDefaultsAreAvailableInCatalog() {
        assertTrue(DesktopWidgetCatalog.defaults.all { id -> DesktopWidgetCatalog.items.any { it.id == id } })
    }
}
