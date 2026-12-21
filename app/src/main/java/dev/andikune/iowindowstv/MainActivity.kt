package dev.andikune.iowindowstv

import android.annotation.SuppressLint
import android.annotation.TargetApi

import android.app.Activity
import android.app.ActivityOptions
import android.media.AudioManager
import android.bluetooth.BluetoothAdapter
import android.app.role.RoleManager
import android.app.AlertDialog
import android.content.Intent
import android.content.IntentFilter
import android.content.ComponentName
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.*
import android.text.Editable
import android.text.TextWatcher
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    internal lateinit var root: FrameLayout
    private lateinit var wallpaperLayer: ImageView
    private lateinit var appGrid: GridLayout
    private lateinit var desktopWidgets: FrameLayout
    internal lateinit var startPanel: LinearLayout
    internal lateinit var startContent: LinearLayout
    internal lateinit var startScroll: ScrollView
    internal lateinit var startHeading: View
    internal lateinit var quickPanel: LinearLayout
    internal lateinit var quickWifiStatus: TextView
    internal lateinit var quickWifiTile: View
    internal lateinit var quickBluetoothStatus: TextView
    internal lateinit var quickBluetoothTile: View
    internal lateinit var quickBatteryStatus: TextView
    internal lateinit var quickVolumeSlider: SeekBar
    internal lateinit var quickBrightnessSlider: SeekBar
    internal lateinit var quickBrightnessLabel: TextView
    private val bluetoothPermissionRequest = 4103
    internal lateinit var notificationPanel: LinearLayout
    internal lateinit var notificationList: LinearLayout
    internal lateinit var notificationAccessButton: TextView
    internal lateinit var calendarMonthTitle: TextView
    internal lateinit var calendarGrid: GridLayout
    internal lateinit var notificationDate: TextView
    internal lateinit var notificationYear: TextView
    internal var calendarMonthOffset = 0
    internal var lastCalendarDayKey = ""
    internal var selectedCalendarDateMillis: Long? = null
    internal lateinit var search: EditText
    private lateinit var clock: TextView
    private lateinit var taskbarApps: LinearLayout
    internal lateinit var prefs: SharedPreferences
    internal val handler = Handler(Looper.getMainLooper())
    private var systemStatusReceiverRegistered = false
    private val systemStatusReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            when (intent?.action) {
                ConnectivityManager.CONNECTIVITY_ACTION,
                android.net.wifi.WifiManager.NETWORK_STATE_CHANGED_ACTION -> updateQuickWifiStatus()
                BluetoothAdapter.ACTION_STATE_CHANGED -> updateQuickBluetoothStatus()
                Intent.ACTION_BATTERY_CHANGED -> updateQuickBatteryStatus()
            }
        }
    }
    internal val apps = mutableListOf<LauncherAppEntry>()
    internal val pinned = linkedSetOf<String>()
    internal val recent = linkedSetOf<String>()
    internal var activePanel = 0 // 0 closed, 1 Start, 2 Quick Settings, 3 Notification Center
    private var movingDesktopWidgetId: String? = null
    private var movingDesktopWidgetOriginal = Pair(0, 0)
    internal var panelAnimationGeneration = 0
    private var wallpaper = 0
    internal var uiScale = 1f
    private var customWallpaperUri: Uri? = null
    private val wallpaperPickerRequest = 4102
    private val windowsFileManager by lazy { WindowsFileManager(this) }
    internal companion object { const val REQUEST_STORAGE_TREE = 4104 }
    private val wallpaperLabels = arrayOf("Windows 11 Bloom")
    internal val notificationRefreshTask = object : Runnable {
        override fun run() {
            if (activePanel == 3) {
                refreshNotifications()
                handler.postDelayed(this, 3_000L)
            }
        }
    }
    private val clockTask = object : Runnable {
        override fun run() {
            val now = Calendar.getInstance()
            if (::clock.isInitialized) clock.text = SimpleDateFormat("HH:mm\ndd MMM", Locale("id", "ID")).format(now.time)
            updateDesktopClockWidgets()
            updateNotificationDate()
            val dayKey = "${now.get(Calendar.YEAR)}-${now.get(Calendar.DAY_OF_YEAR)}"
            if (dayKey != lastCalendarDayKey) {
                lastCalendarDayKey = dayKey
                if (::calendarGrid.isInitialized && calendarMonthOffset == 0) renderCalendarMonth()
            }
            handler.postDelayed(this, 1_000L)
        }
    }

    private fun updateDesktopClockWidgets() {
        if (!::desktopWidgets.isInitialized) return
        for (index in 0 until desktopWidgets.childCount) {
            val frame = desktopWidgets.getChildAt(index) as? FrameLayout ?: continue
            val card = frame.getChildAt(0) as? LinearLayout ?: continue
            for (childIndex in 0 until card.childCount) {
                val row = card.getChildAt(childIndex) as? TextView ?: continue
                when (row.tag) {
                    "clock-widget-value" -> row.text = DesktopWidgetFormatter.clockText(prefs.getInt("desktop_widget_clock_template", 0))
                    "calendar-widget-value" -> row.text = SimpleDateFormat("EEEE, d MMMM yyyy", Locale("id", "ID")).format(Date())
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("launcher_settings", MODE_PRIVATE)
        selectedCalendarDateMillis = prefs.getLong("calendar_selected_date", -1L).takeIf { it >= 0L }
        val metrics = resources.displayMetrics
        val screenWidthDp = metrics.widthPixels / metrics.density
        val screenHeightDp = metrics.heightPixels / metrics.density
        uiScale = LauncherState.responsiveScale(screenWidthDp, screenHeightDp)
        customWallpaperUri = prefs.getString("custom_wallpaper_uri", null)?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val savedOrder = prefs.getString("pinned_order", null)
        if (!savedOrder.isNullOrBlank()) {
            try {
                val array = JSONArray(savedOrder)
                for (i in 0 until array.length()) array.optString(i).takeIf { it.isNotBlank() }?.let { pinned.add(it) }
            } catch (_: Exception) {
                pinned.addAll(prefs.getStringSet("pinned", emptySet()) ?: emptySet())
            }
        } else {
            // Migrate existing favorites while preserving the best order available.
            pinned.addAll(prefs.getStringSet("pinned", emptySet()) ?: emptySet())
        }
        val savedRecentOrder = prefs.getString("recent_order", null)
        if (!savedRecentOrder.isNullOrBlank()) {
            try {
                val array = JSONArray(savedRecentOrder)
                for (i in 0 until array.length()) array.optString(i).takeIf { it.isNotBlank() }?.let { recent.add(it) }
            } catch (_: Exception) {
                recent.addAll(prefs.getStringSet("recent", emptySet()) ?: emptySet())
            }
        } else {
            // Migrate recent apps saved by older versions.
            recent.addAll(prefs.getStringSet("recent", emptySet()) ?: emptySet())
        }
        wallpaper = prefs.getInt("wallpaper", 0).coerceIn(0, wallpaperLabels.lastIndex)
        hideBars()
        buildHome()
        loadApps()
        root.post { appGrid.getChildAt(0)?.requestFocus() ?: root.requestFocus() }
        clockTask.run()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        handler.removeCallbacks(notificationRefreshTask)
        activePanel = 0
        val metrics = resources.displayMetrics
        uiScale = LauncherState.responsiveScale(metrics.widthPixels / metrics.density, metrics.heightPixels / metrics.density)
        buildHome()
        loadApps()
        root.post { appGrid.getChildAt(0)?.requestFocus() ?: root.requestFocus() }
    }

    override fun onResume() {
        super.onResume()
        if (::appGrid.isInitialized) loadApps()
        if (::notificationAccessButton.isInitialized) updateNotificationAccessButton()
        if (::quickWifiStatus.isInitialized) updateQuickWifiStatus()
        if (::quickBluetoothStatus.isInitialized) updateQuickBluetoothStatus()
        if (::quickBatteryStatus.isInitialized) updateQuickBatteryStatus()
        if (::quickVolumeSlider.isInitialized && ::quickBrightnessSlider.isInitialized) refreshQuickSettingsControls()
        registerSystemStatusReceiver()
        if (activePanel == 3) handler.postDelayed(notificationRefreshTask, 3_000L)
        hideBars()
    }

    override fun onPause() {
        handler.removeCallbacks(notificationRefreshTask)
        unregisterSystemStatusReceiver()
        super.onPause()
    }

    private fun registerSystemStatusReceiver() {
        if (systemStatusReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(ConnectivityManager.CONNECTIVITY_ACTION)
            addAction(android.net.wifi.WifiManager.NETWORK_STATE_CHANGED_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(systemStatusReceiver, filter, android.content.Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(systemStatusReceiver, filter)
            }
            systemStatusReceiverRegistered = true
        } catch (_: Exception) {
            systemStatusReceiverRegistered = false
        }
    }

    private fun unregisterSystemStatusReceiver() {
        if (!systemStatusReceiverRegistered) return
        runCatching { unregisterReceiver(systemStatusReceiver) }
        systemStatusReceiverRegistered = false
    }

    override fun onDestroy() {
        handler.removeCallbacks(clockTask)
        handler.removeCallbacks(notificationRefreshTask)
        unregisterSystemStatusReceiver()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun hideBars() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }

    private fun buildHome() {
        root = FrameLayout(this).apply {
            isFocusableInTouchMode = true
            background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        }
        wallpaperLayer = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageDrawable(wallpaperBackground())
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(wallpaperLayer, FrameLayout.LayoutParams(-1, -1))
        // Desktop Windows: pintasan tersusun di sisi kiri, tanpa header aplikasi.
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(20), dp(18), dp(8), dp(70))
        }
        appGrid = GridLayout(this).apply {
            columnCount = 2
            alignmentMode = GridLayout.ALIGN_BOUNDS
            useDefaultMargins = false
            setPadding(0, 0, 0, 0)
        }
        content.addView(appGrid, LinearLayout.LayoutParams(dp(206), -1))
        root.addView(content, FrameLayout.LayoutParams(dp(230), -1, Gravity.TOP or Gravity.START))
        desktopWidgets = FrameLayout(this)
        root.addView(desktopWidgets, FrameLayout.LayoutParams(-1, -1))
        renderDesktopWidgets()
        root.post { renderDesktopWidgets() }
        buildTaskbar()
        buildStartPanel()
        buildQuickPanel()
        buildNotificationPanel()
        setContentView(root)
        root.post {
            resizePanelsForDisplay()
            applyCustomWallpaper()
        }
        root.requestFocus()
    }

    private fun buildTaskbar() {
        // Bar transparan bergaya Windows 11; ikon lokal agar tidak membutuhkan jaringan.
        val bar = FrameLayout(this).apply {
            // Taskbar translucent Windows 11 surface; full-width strip with centered controls.
            background = panelSurface(0xD91C1E22.toInt(), 0)
            setPadding(dp(8), dp(1), dp(8), dp(1))
            elevation = dp(16).toFloat()
        }
        val centerGroup = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun addCenter(symbol: String, label: String, action: () -> Unit) {
            centerGroup.addView(taskButton(symbol, label, action), LinearLayout.LayoutParams(dp(44), dp(44)))
        }
        addCenter("⊞", "Start") { togglePanel(1) }
        addCenter("▦", "Cari aplikasi") { togglePanel(1); search.requestFocus() }
        addCenter("▤", "Aplikasi terbaru") { showRecentApps() }
        addCenter("⚙", "Pengaturan launcher") { showLauncherSettings() }
        taskbarApps = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        centerGroup.addView(taskbarApps, LinearLayout.LayoutParams(-2, -1).apply { leftMargin = dp(5) })
        bar.addView(centerGroup, FrameLayout.LayoutParams(-2, -1, Gravity.CENTER))

        val systemTray = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        systemTray.addView(taskButton("⌁", "Jaringan dan pengaturan cepat") { togglePanel(2) },
            LinearLayout.LayoutParams(dp(38), dp(46)))
        systemTray.addView(taskButton("♫", "Kontrol volume") { showVolumeControl() },
            LinearLayout.LayoutParams(dp(36), dp(46)))
        val batteryButton = taskButton("▰", "Status baterai dan pengaturan daya") { showBatteryOptions() }
        batteryButton.visibility = if (batteryStatusAvailable()) View.VISIBLE else View.GONE
        systemTray.addView(batteryButton, LinearLayout.LayoutParams(dp(36), dp(46)))
        systemTray.addView(taskButton("◉", "Kalender dan notifikasi") { togglePanel(3) },
            LinearLayout.LayoutParams(dp(38), dp(46)))
        clock = TextView(this).apply {
            textSize = scaledSp(11f)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 0.94f)
            setPadding(dp(5), 0, dp(3), 0)
            isFocusable = true
            setOnClickListener { togglePanel(3) }
            setOnFocusChangeListener { v, focused ->
                v.background = if (focused) focusSurface(0xFF34383E.toInt(), 7) else null
            }
        }
        systemTray.addView(clock, LinearLayout.LayoutParams(dp(82), -1))
        bar.addView(systemTray, FrameLayout.LayoutParams(-2, -1, Gravity.END or Gravity.CENTER_VERTICAL))
        bar.addView(View(this).apply { setBackgroundColor(0x24FFFFFF) },
            FrameLayout.LayoutParams(-1, dp(1), Gravity.TOP))
        root.addView(bar, FrameLayout.LayoutParams(-1, dp(48), Gravity.BOTTOM))
    }

    internal fun showRecentApps() {
        val dialogContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(8))
        }
        val desktopHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = rounded(0xFF343A43.toInt(), 8)
        }
        desktopHeader.addView(TextView(this).apply {
            text = "▦"
            textSize = scaledSp(19f)
            setTextColor(0xFF9CCBFA.toInt())
        }, LinearLayout.LayoutParams(dp(30), dp(30)))
        desktopHeader.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = "Riwayat aplikasi"
                textSize = scaledSp(12f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            addView(TextView(this@MainActivity).apply {
                text = "Aplikasi yang dibuka melalui launcher"
                textSize = scaledSp(10f)
                setTextColor(0xFFBFC8D5.toInt())
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        dialogContent.addView(desktopHeader, LinearLayout.LayoutParams(-1, dp(54)))
        dialogContent.addView(TextView(this).apply {
            text = "Aplikasi terbaru"
            textSize = scaledSp(14f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(2), dp(14), 0, dp(8))
        })
        val grid = GridLayout(this).apply {
            columnCount = 2
            useDefaultMargins = false
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(grid)
        }
        lateinit var dialog: AlertDialog
        fun renderCards() {
            grid.removeAllViews()
            val recentApps = recent.toList().asReversed()
                .mapNotNull { pkg -> apps.firstOrNull { it.pkg == pkg } }
            if (recentApps.isEmpty()) {
                grid.addView(TextView(this).apply {
                    text = "Belum ada aplikasi dalam riwayat. Aplikasi yang dibuka dari launcher akan muncul di sini."
                    textSize = scaledSp(12f)
                    setTextColor(0xFFD5DCE6.toInt())
                    setPadding(dp(8), dp(18), dp(8), dp(18))
                }, GridLayout.LayoutParams().apply { width = dp(300) })
                return
            }
            recentApps.forEach { app ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(10), dp(8), dp(8))
                    background = rounded(0xFF353A42.toInt(), 8)
                    isFocusable = true
                    isClickable = true
                    setOnClickListener { dialog.dismiss(); launchApp(app.pkg) }
                    setOnFocusChangeListener { view, focused ->
                        view.background = rounded(if (focused) 0xFF4B5969.toInt() else 0xFF353A42.toInt(), 8)
                    }
                }
                val top = FrameLayout(this)
                top.addView(ImageView(this).apply {
                    setImageDrawable(app.icon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }, FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER))
                val remove = TextView(this).apply {
                    text = "×"
                    textSize = scaledSp(17f)
                    gravity = Gravity.CENTER
                    setTextColor(0xFFE7EAF0.toInt())
                    isFocusable = true
                    isClickable = true
                    contentDescription = "Hapus ${app.label} dari riwayat"
                    background = rounded(0xFF50545B.toInt(), 20)
                    setOnClickListener {
                        recent.remove(app.pkg)
                        saveState()
                        renderTaskbarApps()
                        renderCards()
                    }
                }
                top.addView(remove, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.END or Gravity.TOP))
                card.addView(top, LinearLayout.LayoutParams(-1, dp(48)))
                card.addView(TextView(this).apply {
                    text = app.label
                    textSize = scaledSp(11f)
                    maxLines = 2
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    setPadding(0, dp(7), 0, dp(5))
                }, LinearLayout.LayoutParams(-1, dp(38)))
                card.addView(TextView(this).apply {
                    text = "Buka aplikasi  ›"
                    textSize = scaledSp(10f)
                    gravity = Gravity.CENTER
                    setTextColor(0xFF9CCBFA.toInt())
                }, LinearLayout.LayoutParams(-1, dp(25)))
                grid.addView(card, GridLayout.LayoutParams().apply {
                    width = dp(142)
                    height = dp(132)
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                })
            }
        }
        renderCards()
        dialogContent.addView(scroll, LinearLayout.LayoutParams(-1, dp(300)).apply {
            topMargin = dp(5)
        })
        dialog = AlertDialog.Builder(this)
            .setTitle("Aplikasi terbaru")
            .setView(dialogContent)
            .setNegativeButton("Tutup", null)
            .setNeutralButton("Hapus semua riwayat", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                recent.clear()
                saveState()
                renderTaskbarApps()
                renderCards()
            }
        }
        dialog.show()
    }

    private fun resizePanelsForDisplay() {
        val widthDp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()
        val heightDp = (resources.displayMetrics.heightPixels / resources.displayMetrics.density).toInt()
        val availableWidth = (widthDp - LauncherPanelLayout.START_MENU_HORIZONTAL_MARGIN_DP * 2).coerceAtLeast(1)
        val availableHeight = (heightDp - LauncherPanelLayout.PANEL_VERTICAL_MARGIN_DP).coerceAtLeast(1)
        val startSize = LauncherPanelLayout.startMenu
        startPanel.layoutParams = (startPanel.layoutParams as FrameLayout.LayoutParams).apply {
            width = dp(startSize.widthWithin(availableWidth))
            height = dp(startSize.heightWithin(availableHeight))
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(startSize.bottomMarginDp)
        }
        val quickSize = LauncherPanelLayout.quickSettings
        quickPanel.layoutParams = (quickPanel.layoutParams as FrameLayout.LayoutParams).apply {
            width = dp(quickSize.widthWithin(availableWidth))
            height = quickSize.heightWithin(availableHeight)
            bottomMargin = dp(quickSize.bottomMarginDp)
            rightMargin = dp(quickSize.rightMarginDp)
        }
        val notificationSize = LauncherPanelLayout.notificationCenter
        notificationPanel.layoutParams = (notificationPanel.layoutParams as FrameLayout.LayoutParams).apply {
            width = dp(notificationSize.widthWithin(availableWidth))
            height = dp(notificationSize.heightWithin(availableHeight))
            bottomMargin = dp(notificationSize.bottomMarginDp)
            rightMargin = dp(notificationSize.rightMarginDp)
        }
    }

    internal fun panelTitle(value: String) = TextView(this).apply {
        text = value; textSize = scaledSp(18f); setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
    }

    @Suppress("DEPRECATION")
    private fun loadApps() {
        val pm = packageManager
        val tv = Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.LEANBACK_LAUNCHER")
        val tvResults = pm.queryIntentActivities(tv, PackageManager.MATCH_ALL)
        val launcherResults = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL
        )
        // Combine TV-optimized and ordinary launcher activities so hybrid TV boxes
        // do not hide apps merely because at least one Leanback app is installed.
        val results = LauncherState.uniqueActivitiesByComponent(tvResults + launcherResults) {
            "${it.activityInfo.packageName}/${it.activityInfo.name}"
        }
        val discovered = results.mapNotNull { result ->
            val info = result.activityInfo
            if (info.packageName == packageName) null else LauncherAppEntry(
                info.loadLabel(pm).toString(),
                info.packageName,
                info.loadIcon(pm),
                ComponentName(info.packageName, info.name)
            )
        }
        apps.clear()
        apps.addAll(LauncherAppCatalog.sorted(discovered, Locale.getDefault()))
        val installed = apps.map { it.pkg }.toSet()
        pinned.retainAll(installed); recent.retainAll(installed); saveState()
        renderHome()
        renderTaskbarApps()
        if (::startContent.isInitialized) renderStart(search.text?.toString().orEmpty())
        if (::notificationList.isInitialized) refreshNotifications()
    }

    private fun renderTaskbarApps() {
        if (!::taskbarApps.isInitialized) return
        taskbarApps.removeAllViews()
        recent.toList().asReversed().take(3).mapNotNull { pkg -> apps.firstOrNull { it.pkg == pkg } }.forEach { app ->
            val tile = FrameLayout(this).apply {
                isFocusable = true
                isClickable = true
                contentDescription = app.label
                background = null
                setOnClickListener { launchApp(app.pkg) }
                setOnFocusChangeListener { view, focused ->
                    view.background = if (focused) rounded(0x443F4854, 8) else null
                    view.scaleX = if (focused) 1.06f else 1f
                    view.scaleY = if (focused) 1.06f else 1f
                }
            }
            tile.addView(ImageView(this).apply {
                setImageDrawable(app.icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(4), dp(4), dp(4), dp(4))
            }, FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER))
            tile.addView(View(this).apply {
                setBackgroundColor(0xFF76B9ED.toInt())
            }, FrameLayout.LayoutParams(dp(18), dp(2), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
            taskbarApps.addView(tile, LinearLayout.LayoutParams(dp(42), dp(46)).apply {
                leftMargin = dp(2)
                rightMargin = dp(2)
            })
        }
    }

    private fun renderHome() {
        appGrid.columnCount = 2
        appGrid.removeAllViews()
        appGrid.addView(desktopSystemTile("This PC", R.drawable.ic_desktop_this_pc, "desktop") { openMyComputer() })
        val recycleIcon = if (windowsFileManager.hasTrashItems()) "recyclebinfull" else "recyclebinempty"
        appGrid.addView(desktopSystemTile("Recycle Bin", R.drawable.ic_desktop_recycle_bin, recycleIcon) { openRecycleBin() })
        val favorites = pinned.mapNotNull { pkg -> apps.firstOrNull { it.pkg == pkg } }
        val shown = (if (favorites.isEmpty()) apps else favorites).take(18)
        shown.forEach { appGrid.addView(desktopAppTile(it)) }
        if (shown.isEmpty()) appGrid.addView(TextView(this).apply {
            text = "Tidak ada aplikasi"
            textSize = scaledSp(10f)
            setTextColor(Color.WHITE)
        })
    }

    private fun desktopSystemTile(label: String, iconRes: Int, iconAsset: String? = null, action: () -> Unit): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            contentDescription = label
            setPadding(dp(3), dp(5), dp(3), dp(5))
            setOnClickListener { action() }
            setOnFocusChangeListener { view, focused ->
                view.background = if (focused) rounded(0x554A90C2, 3) else null
                view.scaleX = if (focused) 1.04f else 1f
                view.scaleY = if (focused) 1.04f else 1f
            }
            addView(ImageView(this@MainActivity).apply {
                val windowsIcon = iconAsset?.let { WindowsTaskbarIcon.load(this@MainActivity, it) }
                if (windowsIcon != null) setImageDrawable(windowsIcon) else setImageResource(iconRes)
                tag = "desktop-system-icon:$label"
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dp(42), dp(42)))
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = scaledSp(9f)
                maxLines = 2
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setShadowLayer(2f, 1f, 1f, Color.BLACK)
                setPadding(0, dp(3), 0, 0)
            }, LinearLayout.LayoutParams(dp(88), dp(30)))
            layoutParams = GridLayout.LayoutParams().apply {
                width = dp(96); height = dp(88)
                setMargins(dp(1), dp(1), dp(1), dp(1))
            }
        }

    internal fun openMyComputer() = windowsFileManager.openComputer()
    internal fun openRecycleBin() = windowsFileManager.openRecycleBin()

    internal fun refreshRecycleBinDesktopIcon() {
        if (!::appGrid.isInitialized) return
        val tile = (0 until appGrid.childCount).map { appGrid.getChildAt(it) }
            .firstOrNull { it.contentDescription == "Recycle Bin" } ?: return
        val iconView = tile.findViewWithTag<ImageView>("desktop-system-icon:Recycle Bin") ?: return
        val iconName = if (windowsFileManager.hasTrashItems()) "recyclebinfull" else "recyclebinempty"
        WindowsTaskbarIcon.load(this, iconName)?.let(iconView::setImageDrawable)
    }

    private fun desktopAppTile(app: LauncherAppEntry): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            setPadding(dp(3), dp(5), dp(3), dp(5))
            background = null
            setOnClickListener { launchApp(app.component) }
            setOnLongClickListener { showAppActions(app); true }
            setOnFocusChangeListener { view, focused ->
                view.background = if (focused) rounded(0x554A90C2, 3) else null
                view.scaleX = if (focused) 1.04f else 1f
                view.scaleY = if (focused) 1.04f else 1f
            }
        }
        tile.addView(ImageView(this).apply {
            setImageDrawable(app.icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        tile.addView(TextView(this).apply {
            text = app.label
            textSize = scaledSp(9f)
            maxLines = 2
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setShadowLayer(2f, 1f, 1f, Color.BLACK)
            setPadding(0, dp(3), 0, 0)
        }, LinearLayout.LayoutParams(dp(88), dp(30)))
        tile.layoutParams = GridLayout.LayoutParams().apply {
            width = dp(96)
            height = dp(88)
            setMargins(dp(1), dp(1), dp(1), dp(1))
        }
        return tile
    }

    internal fun showAppActions(app: LauncherAppEntry) {
        val exists = pinned.contains(app.pkg)
        val activities = apps.filter { it.pkg == app.pkg }
        val alternateLabel = "Pilih aktivitas lain (${activities.size})"
        val actions = mutableListOf(if (exists) "Lepas dari Start" else "Sematkan ke Start")
        if (activities.size > 1) actions.add(alternateLabel)
        actions.add("Info aplikasi")
        AlertDialog.Builder(this).setTitle(app.label)
            .setItems(actions.toTypedArray()) { _, which ->
                when (actions[which]) {
                    "Sematkan ke Start", "Lepas dari Start" -> {
                        val updatedPins = LauncherState.togglePinned(pinned, app.pkg)
                        pinned.clear(); pinned.addAll(updatedPins)
                        saveState(); renderHome(); renderStart(search.text.toString())
                    }
                    alternateLabel -> AlertDialog.Builder(this).setTitle("Aktivitas ${app.label}")
                        .setItems(activities.map { it.component.className.substringAfterLast('.') }.toTypedArray()) { _, selected ->
                            activities.getOrNull(selected)?.let { launchApp(it.component) }
                        }.show()
                    else -> try {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app.pkg)))
                    } catch (_: Exception) { Toast.makeText(this, "Info aplikasi tidak tersedia", Toast.LENGTH_SHORT).show() }
                }
            }.show()
    }


    private fun selectedDesktopWidgets(): List<String> {
        val saved = prefs.getString("desktop_widgets", null)
        if (saved.isNullOrBlank()) return DesktopWidgetCatalog.defaults
        return runCatching {
            val array = JSONArray(saved)
            DesktopWidgetCatalog.sanitize((0 until array.length()).map { array.optString(it) })
        }.getOrDefault(DesktopWidgetCatalog.defaults)
    }

    private fun saveDesktopWidgetOrder(ids: List<String>) {
        val clean = DesktopWidgetCatalog.sanitize(ids)
        prefs.edit().putString("desktop_widgets", JSONArray().apply {
            clean.forEach { put(it) }
        }.toString()).apply()
    }

    private fun moveDesktopWidget(id: String, offset: Int) {
        val ordered = selectedDesktopWidgets().toMutableList()
        val index = ordered.indexOf(id)
        val target = index + offset
        if (index < 0 || target !in ordered.indices) return
        val item = ordered.removeAt(index)
        ordered.add(target, item)
        saveDesktopWidgetOrder(ordered)
        renderDesktopWidgets()
    }

    private fun startMovingDesktopWidget(id: String, frame: View) {
        movingDesktopWidgetOriginal = Pair(frame.x.toInt(), frame.y.toInt())
        movingDesktopWidgetId = id
        frame.foreground = focusSurface(0x22315B82, 12)
        frame.contentDescription = "Mode pindahkan $id. Gunakan tombol arah untuk menggeser, OK menyimpan, Back membatalkan."
        frame.post { frame.requestFocus() }
        Toast.makeText(this, "Mode pindahkan: arah = geser, OK = simpan, Back = batal", Toast.LENGTH_LONG).show()
    }

    private fun moveFocusedDesktopWidget(dx: Int, dy: Int) {
        val id = movingDesktopWidgetId ?: return
        val frame = (0 until desktopWidgets.childCount).map { desktopWidgets.getChildAt(it) }
            .firstOrNull { it.tag == "widget-frame:$id" } ?: return
        val maxX = (root.width - frame.width).coerceAtLeast(0)
        val maxY = (root.height - dp(48) - frame.height).coerceAtLeast(0)
        val position = LauncherState.clampWidgetPosition(frame.x + dp(dx), frame.y + dp(dy), maxX, maxY)
        frame.x = position.x
        frame.y = position.y
    }

    private fun finishMovingDesktopWidget(save: Boolean) {
        val id = movingDesktopWidgetId ?: return
        val frame = (0 until desktopWidgets.childCount).map { desktopWidgets.getChildAt(it) }
            .firstOrNull { it.tag == "widget-frame:$id" }
        if (frame != null) {
            if (save) {
                val unit = resources.displayMetrics.density * uiScale
                prefs.edit().putInt("desktop_widget_x_$id", (frame.x / unit).toInt())
                    .putInt("desktop_widget_y_$id", (frame.y / unit).toInt()).apply()
            } else {
                frame.x = movingDesktopWidgetOriginal.first.toFloat()
                frame.y = movingDesktopWidgetOriginal.second.toFloat()
            }
            frame.foreground = null
            frame.contentDescription = "$id. Tekan OK untuk pengaturan; pilih Mode Pindahkan untuk menggeser."
            frame.requestFocus()
        }
        movingDesktopWidgetId = null
        Toast.makeText(this, if (save) "Posisi widget disimpan" else "Pemindahan dibatalkan", Toast.LENGTH_SHORT).show()
    }

    private fun showClockWidgetTemplates() {
        val templates = arrayOf(
            "Digital ringkas — 13:54",
            "Tanggal lengkap + detik — Minggu, 20 Desember 2026\n13:54:23",
            "Tanggal lengkap + jam — Minggu, 20 Desember 2026\n13:54",
            "Jam dengan detik di atas tanggal",
            "Tanggal singkat + jam — Min, 20 Des 2026 · 13:54",
            "Format 12 jam + tanggal"
        )
        val selected = prefs.getInt("desktop_widget_clock_template", 0).coerceIn(0, templates.lastIndex)
        AlertDialog.Builder(this)
            .setTitle("Template widget jam")
            .setSingleChoiceItems(templates, selected) { dialog, which ->
                prefs.edit().putInt("desktop_widget_clock_template", which).apply()
                renderDesktopWidgets()
                dialog.dismiss()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun changeDesktopWidgetSize(id: String, delta: Int) {
        val key = "desktop_widget_size_$id"
        val size = (prefs.getInt(key, 1) + delta).coerceIn(0, 2)
        prefs.edit().putInt(key, size).apply()
        renderDesktopWidgets()
    }

    private fun showDesktopWidgetActions(id: String) {
        val order = selectedDesktopWidgets()
        val size = prefs.getInt("desktop_widget_size_$id", 1).coerceIn(0, 2)
        val sizeLabel = arrayOf("Kecil", "Sedang", "Besar")[size]
        val actions = arrayOf(
            "Pindahkan ke atas",
            "Pindahkan ke bawah",
            "Perkecil ukuran",
            "Perbesar ukuran",
            "Ukuran saat ini: $sizeLabel"
        ) + if (id == "clock") {
            arrayOf("Pilih template jam", "Buka Pengaturan Cepat", "Mode Pindahkan (remote)", "Nonaktifkan widget")
        } else {
            arrayOf("Buka Pengaturan Cepat", "Mode Pindahkan (remote)", "Nonaktifkan widget")
        }
        AlertDialog.Builder(this).setTitle(DesktopWidgetCatalog.items.first { it.id == id }.label)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> moveDesktopWidget(id, -1)
                    1 -> moveDesktopWidget(id, 1)
                    2 -> changeDesktopWidgetSize(id, -1)
                    3 -> changeDesktopWidgetSize(id, 1)
                    5 -> if (id == "clock") showClockWidgetTemplates() else togglePanel(2)
                    6 -> if (id == "clock") togglePanel(2) else {
                        val frame = (0 until desktopWidgets.childCount).map { desktopWidgets.getChildAt(it) }
                            .firstOrNull { it.tag == "widget-frame:$id" }
                        if (frame != null) startMovingDesktopWidget(id, frame)
                    }
                    7 -> if (id == "clock") {
                        val frame = (0 until desktopWidgets.childCount).map { desktopWidgets.getChildAt(it) }
                            .firstOrNull { it.tag == "widget-frame:$id" }
                        if (frame != null) startMovingDesktopWidget(id, frame)
                    } else saveDesktopWidgetOrder(order.filterNot { it == id }).also { renderDesktopWidgets() }
                    8 -> saveDesktopWidgetOrder(order.filterNot { it == id }).also { renderDesktopWidgets() }
                }
            }.show()
    }

    private fun showWidgetSettings() {
        val widgets = DesktopWidgetCatalog.items
        val selected = selectedDesktopWidgets().toMutableSet()
        val rows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(4), dp(18), dp(4))
        }
        val count = TextView(this).apply {
            textSize = scaledSp(11f)
            setTextColor(0xFFBFC9D8.toInt())
            setPadding(dp(2), 0, 0, dp(10))
        }
        fun updateCount() {
            count.text = "${selected.size} dari ${widgets.size} widget dipilih"
        }
        rows.addView(count, LinearLayout.LayoutParams(-1, dp(30)))
        widgets.forEach { widget ->
            val iconRes = when (widget.id) {
                "clock" -> R.drawable.ic_widget_clock
                "calendar" -> R.drawable.ic_widget_calendar
                "device" -> R.drawable.ic_widget_device
                else -> R.drawable.ic_widget_settings
            }
            val description = when (widget.id) {
                "clock" -> "Waktu saat ini dan tanggal"
                "calendar" -> "Tanggal dan hari berjalan"
                "device" -> "Versi Android dan informasi perangkat"
                else -> "Akses cepat ke panel pengaturan"
            }
            val check = CheckBox(this).apply {
                text = widget.label
                textSize = scaledSp(13f)
                setTextColor(Color.WHITE)
                buttonTintList = android.content.res.ColorStateList.valueOf(0xFF60AFFF.toInt())
                isChecked = widget.id in selected
                isFocusable = true
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selected.add(widget.id) else selected.remove(widget.id)
                    updateCount()
                }
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(7), dp(10), dp(7))
                background = rounded(0xFF34383E.toInt(), 8)
                isFocusable = true
                isClickable = true
                setOnClickListener { check.isChecked = !check.isChecked }
                setOnFocusChangeListener { view, focused ->
                    view.background = rounded(if (focused) 0xFF4A5665.toInt() else 0xFF34383E.toInt(), 8)
                }
            }
            row.addView(ImageView(this).apply {
                setImageResource(iconRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dp(26), dp(26)).apply { rightMargin = dp(10) })
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                addView(check, LinearLayout.LayoutParams(-1, dp(30)))
                addView(TextView(this@MainActivity).apply {
                    text = description
                    textSize = scaledSp(10f)
                    setTextColor(0xFFBFC9D8.toInt())
                    setPadding(dp(2), 0, 0, 0)
                })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            rows.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(7)
            })
        }
        updateCount()
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(rows)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Widget desktop")
            .setMessage("Pilih widget yang ingin ditampilkan di desktop.")
            .setView(scroll)
            .setPositiveButton("Terapkan", null)
            .setNegativeButton("Batal", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val previousOrder = selectedDesktopWidgets()
                val ordered = previousOrder.filter { it in selected } +
                    widgets.map { it.id }.filter { it in selected && it !in previousOrder }
                saveDesktopWidgetOrder(ordered)
                renderDesktopWidgets()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun renderDesktopWidgets() {
        if (!::desktopWidgets.isInitialized) return
        desktopWidgets.removeAllViews()
        selectedDesktopWidgets().forEachIndexed { index, id ->
            val widgetSize = prefs.getInt("desktop_widget_size_$id", 1).coerceIn(0, 2)
            val savedWidth = prefs.getInt("desktop_widget_width_$id", 266).coerceIn(180, 390)
            val savedHeight = prefs.getInt("desktop_widget_height_$id", when (widgetSize) { 0 -> 76; 2 -> 132; else -> 104 }).coerceIn(76, 300)
            val frame = FrameLayout(this).apply { tag = "widget-frame:$id"; isFocusable = true }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(11), dp(14), dp(11))
                background = panelSurface(0xD92A3039.toInt(), 12)
                isFocusable = true
                isClickable = true
                contentDescription = "$id, ukuran ${arrayOf("kecil", "sedang", "besar")[widgetSize]}. Tekan untuk pengaturan widget."
                // Gesture sentuh ditangani pada kartu; klik D-pad/OK memakai aksi yang sama.
                setOnClickListener { if (movingDesktopWidgetId == null) showDesktopWidgetActions(id) }
                var touchStartX = 0f
                var touchStartY = 0f
                var widgetStartX = 0f
                var widgetStartY = 0f
                var touchMoved = false
                setOnTouchListener { _, event ->
                    val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> {
                            touchStartX = event.rawX
                            touchStartY = event.rawY
                            widgetStartX = frame.x
                            widgetStartY = frame.y
                            touchMoved = false
                            true
                        }
                        android.view.MotionEvent.ACTION_MOVE -> {
                            val dx = event.rawX - touchStartX
                            val dy = event.rawY - touchStartY
                            if (!touchMoved && (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop)) {
                                touchMoved = true
                                frame.foreground = focusSurface(0x22315B82, 12)
                            }
                            if (touchMoved) {
                                val maxX = (desktopWidgets.width - frame.width).coerceAtLeast(0)
                                val maxY = (desktopWidgets.height - dp(48) - frame.height).coerceAtLeast(0)
                                val position = LauncherState.clampWidgetPosition(widgetStartX + dx, widgetStartY + dy, maxX, maxY)
                                frame.x = position.x
                                frame.y = position.y
                            }
                            true
                        }
                        android.view.MotionEvent.ACTION_UP -> {
                            if (touchMoved) {
                                val unit = resources.displayMetrics.density * uiScale
                                prefs.edit()
                                    .putInt("desktop_widget_x_$id", (frame.x / unit).toInt())
                                    .putInt("desktop_widget_y_$id", (frame.y / unit).toInt())
                                    .apply()
                                frame.foreground = null
                                Toast.makeText(context, "Posisi widget disimpan", Toast.LENGTH_SHORT).show()
                            } else if (movingDesktopWidgetId == null) {
                                performClick()
                            }
                            true
                        }
                        android.view.MotionEvent.ACTION_CANCEL -> {
                            if (touchMoved) {
                                frame.x = widgetStartX
                                frame.y = widgetStartY
                                frame.foreground = null
                            }
                            true
                        }
                        else -> true
                    }
                }
                setOnFocusChangeListener { v, focused ->
                    v.alpha = if (focused) 1f else 0.94f
                    v.scaleX = if (focused) 1.015f else 1f
                    v.scaleY = if (focused) 1.015f else 1f
                }
            }
            val title = DesktopWidgetCatalog.items.first { it.id == id }.label
            val widgetIcon = when (id) {
                "clock" -> R.drawable.ic_widget_clock
                "calendar" -> R.drawable.ic_widget_calendar
                "device" -> R.drawable.ic_widget_device
                else -> R.drawable.ic_widget_settings
            }
            card.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(widgetIcon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { rightMargin = dp(8) })
                addView(TextView(this@MainActivity).apply {
                    text = title; textSize = scaledSp(12f); typeface = Typeface.DEFAULT_BOLD
                    setTextColor(0xFFF4F6FA.toInt())
                })
            })
            val detail = when (id) {
                "clock" -> DesktopWidgetFormatter.clockText(prefs.getInt("desktop_widget_clock_template", 0))
                "calendar" -> SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
                "device" -> "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}\n${Build.MODEL}"
                "settings" -> "Wi-Fi · Bluetooth · Tampilan · Suara"
                else -> ""
            }
            card.addView(TextView(this).apply {
                text = detail
                if (id == "clock") tag = "clock-widget-value"
                if (id == "calendar") tag = "calendar-widget-value"
                textSize = scaledSp(when (widgetSize) { 0 -> 9f; 2 -> 13f; else -> 11f })
                setTextColor(0xFFD8DEE8.toInt())
                maxLines = if (id == "clock" && prefs.getInt("desktop_widget_clock_template", 0) != 0) 3 else if (widgetSize == 0) 1 else 3
                setPadding(0, dp(6), 0, 0)
            })
            frame.addView(card, FrameLayout.LayoutParams(-1, -1))
            val resizeGrip = TextView(this).apply {
                text = "◢"
                textSize = scaledSp(18f)
                gravity = Gravity.CENTER
                setTextColor(0xFFE4EAF2.toInt())
                background = rounded(0x553F536A, 5)
                contentDescription = "Tarik untuk mengubah ukuran widget"
                isFocusable = true
                isClickable = true
                setOnClickListener { showDesktopWidgetActions(id) }
                setOnTouchListener { handle, event ->
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> {
                            handle.tag = floatArrayOf(event.rawX, event.rawY, savedWidth.toFloat(), savedHeight.toFloat())
                            true
                        }
                        android.view.MotionEvent.ACTION_MOVE -> {
                            val start = handle.tag as? FloatArray ?: return@setOnTouchListener true
                            val unit = resources.displayMetrics.density * uiScale
                            val dx = ((event.rawX - start[0]) / unit).toInt()
                            val dy = ((event.rawY - start[1]) / unit).toInt()
                            val maxWidth = ((root.width / unit) * 0.48f).toInt().coerceAtLeast(180).coerceAtMost(390)
                            val size = LauncherState.resizeWidget(start[2].toInt(), start[3].toInt(), dx, dy, maxWidth)
                            val width = size.width
                            val height = size.height
                            frame.layoutParams = (frame.layoutParams as? FrameLayout.LayoutParams
                                ?: FrameLayout.LayoutParams(dp(width), dp(height))).apply {
                                this.width = dp(width)
                                this.height = dp(height)
                            }
                            frame.requestLayout()
                            true
                        }
                        android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                            val start = handle.tag as? FloatArray
                            if (start != null) {
                                val unit = resources.displayMetrics.density * uiScale
                                val cancelled = event.actionMasked == android.view.MotionEvent.ACTION_CANCEL
                                val dx = if (cancelled) 0 else ((event.rawX - start[0]) / unit).toInt()
                                val dy = if (cancelled) 0 else ((event.rawY - start[1]) / unit).toInt()
                                val maxWidth = ((root.width / unit) * 0.48f).toInt().coerceAtLeast(180).coerceAtMost(390)
                                val size = LauncherState.resizeWidget(start[2].toInt(), start[3].toInt(), dx, dy, maxWidth)
                                val width = size.width
                                val height = size.height
                                frame.layoutParams = (frame.layoutParams as FrameLayout.LayoutParams).apply {
                                    this.width = dp(width)
                                    this.height = dp(height)
                                }
                                if (!cancelled) prefs.edit().putInt("desktop_widget_width_$id", width)
                                    .putInt("desktop_widget_height_$id", height).apply()
                                frame.requestLayout()
                                handle.tag = null
                            }
                            true
                        }
                        else -> true
                    }
                }
            }
            frame.addView(resizeGrip, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.BOTTOM or Gravity.END).apply {
                rightMargin = dp(3)
                bottomMargin = dp(3)
            })
            val unit = resources.displayMetrics.density * uiScale
            val defaultX = ((desktopWidgets.width / unit).toInt() - savedWidth - 24).coerceAtLeast(250)
            val savedX = prefs.getInt("desktop_widget_x_$id", defaultX).coerceAtLeast(0)
            val savedY = prefs.getInt("desktop_widget_y_$id", 24 + index * (savedHeight + 12)).coerceAtLeast(0)
            desktopWidgets.addView(frame, FrameLayout.LayoutParams(dp(savedWidth), dp(savedHeight)).apply {
                gravity = Gravity.TOP or Gravity.LEFT
            })
            frame.post {
                val maxX = (root.width - frame.width).coerceAtLeast(0)
                val maxY = (root.height - dp(48) - frame.height).coerceAtLeast(0)
                val x = dp(savedX).coerceIn(0, maxX)
                val y = dp(savedY).coerceIn(0, maxY)
                frame.x = x.toFloat()
                frame.y = y.toFloat()
                val unit = resources.displayMetrics.density * uiScale
                val normalizedX = (x / unit).toInt()
                val normalizedY = (y / unit).toInt()
                if (normalizedX != savedX || normalizedY != savedY) {
                    prefs.edit().putInt("desktop_widget_x_$id", normalizedX)
                        .putInt("desktop_widget_y_$id", normalizedY).apply()
                }
            }
        }
    }

    internal fun showLauncherSettings() {
        AlertDialog.Builder(this).setTitle("Pengaturan iOWindows TV")
            .setItems(arrayOf("Widget desktop", "Ganti wallpaper", "Kelola aplikasi favorit", "Pilih launcher default", "Pengaturan Android", "Akses notifikasi")) { _, which ->
                when (which) {
                    0 -> showWidgetSettings()
                    1 -> showWallpapers()
                    2 -> showFavorites()
                    3 -> openDefaultLauncherSettings()
                    4 -> openSettings()
                    5 -> openSystemAction(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                }
            }.show()
    }

    private fun wallpaperBackground(): android.graphics.drawable.Drawable {
        return WallpaperAssetLoader.defaultBackground(this)
    }

    private fun showWallpapers() {
        val options = wallpaperLabels + "Pilih gambar dari perangkat"
        AlertDialog.Builder(this).setTitle("Wallpaper")
            .setItems(options) { dialog, which ->
                if (which == wallpaperLabels.size) {
                    dialog.dismiss()
                    openWallpaperPicker()
                } else {
                    wallpaper = which
                    customWallpaperUri = null
                    prefs.edit().putInt("wallpaper", which).remove("custom_wallpaper_uri").apply()
                    wallpaperLayer.setImageDrawable(wallpaperBackground())
                    dialog.dismiss()
                }
            }.setNegativeButton("Batal", null).show()
    }

    private fun openWallpaperPicker() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }
            startActivityForResult(intent, wallpaperPickerRequest)
        } catch (_: Exception) {
            Toast.makeText(this, "Pemilih gambar tidak tersedia", Toast.LENGTH_SHORT).show()
        }
    }

    @SuppressLint("WrongConstant")
    @Deprecated("Dipertahankan untuk kompatibilitas Android 6")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != wallpaperPickerRequest || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            if ((data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) {
                runCatching {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            customWallpaperUri = uri
            prefs.edit().putString("custom_wallpaper_uri", uri.toString()).apply()
            applyCustomWallpaper()
        } catch (_: Exception) {
            Toast.makeText(this, "Gambar wallpaper tidak dapat dibuka", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyCustomWallpaper() {
        val uri = customWallpaperUri ?: return
        try {
            wallpaperLayer.setImageDrawable(WallpaperAssetLoader.loadCustom(this, uri))
        } catch (_: Exception) {
            customWallpaperUri = null
            prefs.edit().remove("custom_wallpaper_uri").apply()
            Toast.makeText(this, "Wallpaper kustom tidak dapat dimuat", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showFavorites() {
        if (apps.isEmpty()) return
        val ordered = LinkedHashSet(pinned)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(list) }

        val orderButtons = linkedMapOf<String, Pair<TextView, TextView>>()

        fun refreshOrderButtons() {
            orderButtons.forEach { (packageName, buttons) ->
                val index = ordered.indexOf(packageName)
                buttons.first.isEnabled = index > 0
                buttons.second.isEnabled = index >= 0 && index < ordered.size - 1
                buttons.first.alpha = if (buttons.first.isEnabled) 1f else 0.35f
                buttons.second.alpha = if (buttons.second.isEnabled) 1f else 0.35f
            }
        }

        fun renderRows() {
            list.removeAllViews()
            orderButtons.clear()
            val orderedApps = ordered.mapNotNull { packageName ->
                apps.firstOrNull { it.pkg == packageName }
            } + apps.filterNot { app -> ordered.contains(app.pkg) }
            orderedApps.forEach { app ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(4), dp(3), dp(4), dp(3))
                }
                val check = CheckBox(this).apply {
                    text = app.label
                    textSize = scaledSp(13f)
                    setTextColor(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) ordered.add(app.pkg) else ordered.remove(app.pkg)
                        refreshOrderButtons()
                    }
                    isChecked = ordered.contains(app.pkg)
                }
                row.addView(check)
                val up = taskButton("↑", "Naikkan urutan") {
                    val moved = LauncherState.movePinned(ordered, app.pkg, -1)
                    ordered.clear(); ordered.addAll(moved)
                    renderRows()
                }
                up.textSize = scaledSp(17f)
                val down = taskButton("↓", "Turunkan urutan") {
                    val moved = LauncherState.movePinned(ordered, app.pkg, 1)
                    ordered.clear(); ordered.addAll(moved)
                    renderRows()
                }
                down.textSize = scaledSp(17f)
                orderButtons[app.pkg] = up to down
                row.addView(up, LinearLayout.LayoutParams(dp(42), dp(40)).apply { leftMargin = dp(3) })
                row.addView(down, LinearLayout.LayoutParams(dp(42), dp(40)).apply { leftMargin = dp(3) })
                list.addView(row)
            }
            refreshOrderButtons()
        }
        renderRows()
        AlertDialog.Builder(this).setTitle("Aplikasi favorit · atur urutan")
            .setView(scroll)
            .setPositiveButton("Simpan") { _, _ ->
                pinned.clear(); pinned.addAll(ordered)
                saveState(); renderHome(); renderStart(search.text.toString())
            }
            .setNegativeButton("Batal", null).show()
    }

    internal fun showVolumeControl() {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val stream = AudioManager.STREAM_MUSIC
        val maxVolume = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
        val currentVolume = audio.getStreamVolume(stream).coerceIn(0, maxVolume)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val value = TextView(this).apply {
            text = "Volume media: " + (currentVolume * 100 / maxVolume) + "%"
            textSize = scaledSp(13f)
            setTextColor(Color.WHITE)
        }
        val slider = SeekBar(this).apply {
            max = maxVolume
            progress = currentVolume
            contentDescription = "Atur volume media"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        audio.setStreamVolume(stream, progress, 0)
                        value.text = "Volume media: " + (progress * 100 / maxVolume) + "%"
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        content.addView(value)
        content.addView(slider, LinearLayout.LayoutParams(-1, dp(48)))
        AlertDialog.Builder(this)
            .setTitle("Volume")
            .setView(content)
            .setNeutralButton(if (currentVolume == 0) "Aktifkan suara" else "Bisukan") { _, _ ->
                audio.setStreamVolume(stream, if (currentVolume == 0) (maxVolume / 2).coerceAtLeast(1) else 0, 0)
            }
            .setPositiveButton("Pengaturan suara") { _, _ -> openSystemAction(Settings.ACTION_SOUND_SETTINGS) }
            .setNegativeButton("Tutup", null)
            .show()
    }

    internal fun showBatteryOptions() {
        AlertDialog.Builder(this)
            .setTitle("Baterai dan daya")
            .setMessage(batteryStatusLabel() + "\n\nPengaturan lanjutan dikelola oleh Android dan perangkat TV.")
            .setPositiveButton("Pengaturan daya") { _, _ ->
                openSystemAction(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    internal fun showPowerMenu() {
        AlertDialog.Builder(this).setTitle("Daya")
            .setItems(arrayOf("Kembali ke launcher", "Pengaturan daya Android", "Pengaturan perangkat")) { _, which ->
                when (which) {
                    0 -> moveTaskToBack(true)
                    1 -> openSystemAction(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                    else -> openSettings()
                }
            }.setNegativeButton("Batal", null).show()
    }

    private fun hasNotificationAccess(): Boolean {
        val enabledListeners = Settings.Secure.getString(
            contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        val expected = ComponentName(this, LauncherNotificationListener::class.java)
        return enabledListeners.split(':').any { entry ->
            ComponentName.unflattenFromString(entry) == expected
        }
    }

    internal fun updateNotificationAccessButton() {
        if (!::notificationAccessButton.isInitialized) return
        val enabled = hasNotificationAccess()
        notificationAccessButton.text = if (enabled) "Akses notifikasi aktif · Kelola" else "Aktifkan akses notifikasi"
        notificationAccessButton.contentDescription = if (enabled) {
            "Akses notifikasi aktif. Buka pengaturan untuk mengelola."
        } else {
            "Akses notifikasi belum aktif. Buka pengaturan untuk mengaktifkan."
        }
    }

    internal fun refreshNotifications() {
        if (!::notificationList.isInitialized) return
        notificationList.removeAllViews()
        val accessEnabled = hasNotificationAccess()
        val raw = getSharedPreferences("launcher_notifications", MODE_PRIVATE).getString("items", "[]") ?: "[]"
        val items = try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index)
                val display = (item?.optString("display") ?: array.optString(index)).trim()
                display.takeIf { it.isNotBlank() }?.let {
                    NotificationEntry(it, item?.optString("package").orEmpty(), item?.optString("key").orEmpty())
                }
            }
        } catch (_: Exception) { emptyList() }
        if (!accessEnabled) notificationList.addView(TextView(this).apply {
            text = "Akses notifikasi belum aktif. Aktifkan izin agar notifikasi perangkat tampil di sini."
            textSize = scaledSp(11f); setTextColor(0xFFB8C5D8.toInt()); setPadding(0, dp(8), 0, dp(8))
        }) else if (items.isEmpty()) notificationList.addView(TextView(this).apply {
            text = "Belum ada notifikasi baru."
            textSize = scaledSp(11f); setTextColor(0xFFB8C5D8.toInt()); setPadding(0, dp(8), 0, dp(8))
        }) else items.take(20).forEach { entry ->
            notificationList.addView(TextView(this).apply {
                text = entry.display
                textSize = scaledSp(11f)
                setTextColor(Color.WHITE)
                background = rounded(0xB83B3D42.toInt(), 8)
                setPadding(dp(12), dp(9), dp(12), dp(9))
                isFocusable = entry.packageName.isNotBlank()
                isClickable = entry.packageName.isNotBlank()
                contentDescription = if (entry.packageName.isNotBlank()) {
                    "Buka aplikasi asal notifikasi: ${entry.display}"
                } else entry.display
                if (entry.packageName.isNotBlank()) setOnClickListener {
                    if (entry.key.isNotBlank() && LauncherNotificationListener.openNotification(entry.key)) closePanels()
                    else openNotificationApp(entry.packageName)
                }
                setOnFocusChangeListener { view, focused ->
                    view.background = if (focused) focusSurface(0xFF51565E.toInt(), 8)
                        else rounded(0xB83B3D42.toInt(), 8)
                }
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        }
        updateNotificationAccessButton()
    }

    private fun openNotificationApp(packageName: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent == null) {
            Toast.makeText(this, "Aplikasi asal notifikasi tidak dapat dibuka", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(launchIntent)
            closePanels()
        } catch (_: Exception) {
            Toast.makeText(this, "Aplikasi asal notifikasi tidak dapat dibuka", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveState() {
        val orderedPins = JSONArray()
        pinned.forEach { orderedPins.put(it) }
        val orderedRecent = JSONArray()
        recent.forEach { orderedRecent.put(it) }
        prefs.edit()
            .putString("pinned_order", orderedPins.toString())
            .putString("recent_order", orderedRecent.toString())
            .putStringSet("pinned", HashSet(pinned))
            .putStringSet("recent", HashSet(recent))
            .apply()
    }

    private val taskbarIconCache = mutableMapOf<String, android.graphics.drawable.Drawable?>()

    internal fun taskButton(symbol: String, description: String, action: () -> Unit) = TextView(this).apply {
        val assetName = when (symbol) {
            "⊞" -> "start"
            "▦" -> "search"
            "▤" -> "taskview"
            "⚙" -> "settings"
            "◉" -> "calendar"
            "⌁" -> "network"
            "♫" -> "speaker"
            "▰" -> "battery"
            "⏻" -> "power"
            "×" -> "close"
            else -> null
        }
        val fallbackRes = when (symbol) {
            "⊞" -> R.drawable.ic_task_start
            "▦" -> R.drawable.ic_task_search
            "⚙" -> R.drawable.ic_task_settings
            "◉" -> R.drawable.ic_task_notifications
            "⌁" -> R.drawable.ic_task_network
            "⏻" -> R.drawable.ic_task_power
            "×" -> R.drawable.ic_task_close
            else -> 0
        }
        text = if (assetName == null) symbol else ""
        textSize = scaledSp(20f)
        gravity = Gravity.CENTER
        setTextColor(0xFFF3F3F3.toInt())
        val icon = assetName?.let { WindowsTaskbarIcon.load(this@MainActivity, it) }
        if (icon != null) {
            val iconSize = dp(27)
            icon.setBounds(0, 0, iconSize, iconSize)
            setCompoundDrawables(null, icon, null, null)
        } else if (fallbackRes != 0) {
            setCompoundDrawablesWithIntrinsicBounds(0, fallbackRes, 0, 0)
        } else if (assetName != null) {
            text = symbol
        }
        compoundDrawablePadding = 0
        background = null
        contentDescription = description
        isFocusable = true
        isClickable = true
        setOnClickListener { action() }
        setOnFocusChangeListener { v, focused ->
            v.background = if (focused) focusSurface(0xFF34383E.toInt(), 8) else null
        }
    }

    internal fun launchApp(pkg: String) {
        val app = apps.firstOrNull { it.pkg == pkg }
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: app?.let {
            Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.LEANBACK_LAUNCHER").setComponent(it.component)
        }
        if (intent != null) launchAppIntent(pkg, intent)
        else Toast.makeText(this, "Aplikasi tidak dapat dibuka", Toast.LENGTH_SHORT).show()
    }

    internal fun launchApp(component: ComponentName) {
        launchAppIntent(component.packageName, Intent(Intent.ACTION_MAIN).setComponent(component))
    }

    @TargetApi(Build.VERSION_CODES.N)
    private fun launchAppIntent(pkg: String, intent: Intent) {
        val unavailableReason = freeformUnavailableReason(intent)
        if (unavailableReason != null) {
            showFullScreenFallback(pkg, intent, unavailableReason)
            return
        }

        val metrics = resources.displayMetrics
        val bounds = DesktopWindowPolicy.windowBounds(metrics.widthPixels, metrics.heightPixels)
        if (bounds == null) {
            showFullScreenFallback(pkg, intent, "Ukuran layar perangkat tidak dapat digunakan untuk membuat jendela.")
            return
        }

        try {
            val launchOptions = ActivityOptions.makeBasic().setLaunchBounds(
                Rect(bounds.left, bounds.top, bounds.right, bounds.bottom)
            )
            startActivity(intent, launchOptions.toBundle())
            recordLaunchedApp(pkg)
            closePanels()
        } catch (_: Exception) {
            showFullScreenFallback(
                pkg,
                intent,
                "Android menolak pembukaan aplikasi dalam mode jendela pada perangkat ini."
            )
        }
    }

    private fun freeformUnavailableReason(intent: Intent): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return "Mode jendela bebas memerlukan Android 7.0 atau lebih baru."
        }
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)) {
            return "Perangkat atau firmware Android TV ini tidak menyediakan dukungan jendela bebas."
        }
        val activityInfo = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            ?: return "Aktivitas utama aplikasi tidak dapat dikenali oleh Android."
        return null
    }

    private fun showFullScreenFallback(pkg: String, intent: Intent, reason: String) {
        AlertDialog.Builder(this)
            .setTitle("Tidak dapat dibuka dalam jendela")
            .setMessage(
                "$reason\n\nAplikasi ini tidak dapat ditampilkan sebagai jendela di atas desktop iOWindows-TV."
            )
            .setPositiveButton("Buka full utuh") { _, _ ->
                launchAppFullScreen(pkg, intent)
            }
            .setNegativeButton("Kembali") { _, _ ->
                closePanels()
            }
            .setCancelable(false)
            .show()
    }

    private fun launchAppFullScreen(pkg: String, intent: Intent) {
        try {
            startActivity(intent)
            recordLaunchedApp(pkg)
            closePanels()
        } catch (_: Exception) {
            Toast.makeText(this, "Aktivitas aplikasi tidak dapat dibuka", Toast.LENGTH_SHORT).show()
        }
    }

    private fun recordLaunchedApp(pkg: String) {
        val updatedRecent = LauncherState.appendRecent(recent, pkg)
        recent.clear()
        recent.addAll(updatedRecent)
        saveState()
        renderTaskbarApps()
    }

    private fun openDefaultLauncherSettings() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = getSystemService(RoleManager::class.java)
                if (roleManager?.isRoleAvailable(RoleManager.ROLE_HOME) == true &&
                    !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
                ) {
                    startActivity(roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME))
                    closePanels()
                    return
                }
            }
            openSystemAction(Settings.ACTION_HOME_SETTINGS)
        } catch (_: Exception) {
            openSystemAction(Settings.ACTION_HOME_SETTINGS)
        }
    }

    private fun batteryStatusAvailable(): Boolean {
        return try {
            val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
            battery.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) >= 0 &&
                battery.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) > 0
        } catch (_: Exception) { false }
    }

    internal fun refreshQuickSettingsControls() {
        if (::quickVolumeSlider.isInitialized) {
            val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
            val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            quickVolumeSlider.max = maxVolume
            quickVolumeSlider.progress = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxVolume)
        }
        if (::quickBrightnessSlider.isInitialized && ::quickBrightnessLabel.isInitialized) {
            val allowed = Settings.System.canWrite(this)
            quickBrightnessSlider.isEnabled = allowed
            quickBrightnessLabel.text = if (allowed) "Kecerahan" else "Izinkan kecerahan"
            quickBrightnessSlider.progress = try {
                Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128).coerceIn(1, 255)
            } catch (_: Exception) { 128 }
        }
    }

    internal fun updateQuickBatteryStatus() {
        if (!::quickBatteryStatus.isInitialized) return
        quickBatteryStatus.visibility = if (batteryStatusAvailable()) View.VISIBLE else View.GONE
        quickBatteryStatus.text = "▰  " + batteryStatusLabel() + "   ›"
    }

    internal fun batteryStatusLabel(): String {
        return try {
            val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return "Baterai tidak tersedia pada perangkat ini"
            val level = battery.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val scale = battery.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || scale <= 0) return "Baterai tidak tersedia pada perangkat ini"
            val percent = (level * 100 / scale).coerceIn(0, 100)
            val status = battery.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
            val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
                status == android.os.BatteryManager.BATTERY_STATUS_FULL
            "Baterai  •  " + percent + "%" + if (charging) "  •  Mengisi daya" else ""
        } catch (_: Exception) {
            "Baterai: status tidak tersedia"
        }
    }

    internal fun wifiIsConnected(): Boolean {
        return try {
            val connectivity = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = connectivity.activeNetwork ?: return false
            val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        } catch (_: Exception) {
            false
        }
    }

    internal fun wifiConnectionLabel(): String =
        if (wifiIsConnected()) "Terhubung ke jaringan Wi-Fi" else "Tidak terhubung ke Wi-Fi"


    internal fun ensureBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT), bluetoothPermissionRequest)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == bluetoothPermissionRequest) updateQuickBluetoothStatus()
        if (requestCode == WindowsFileManager.PERMISSION_REQUEST) windowsFileManager.onPermissionResult(grantResults)
    }

    @Suppress("DEPRECATION")
    internal fun bluetoothConnectionLabel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return "Izin diperlukan untuk membaca status"
        return try {
            val adapter = BluetoothAdapter.getDefaultAdapter() ?: return "Bluetooth tidak tersedia"
            if (adapter.isEnabled) "Bluetooth aktif" else "Bluetooth nonaktif"
        } catch (_: SecurityException) {
            "Status Bluetooth tidak tersedia"
        } catch (_: Exception) {
            "Status Bluetooth tidak tersedia"
        }
    }

    internal fun updateQuickBluetoothStatus() {
        if (!::quickBluetoothStatus.isInitialized) return
        val status = bluetoothConnectionLabel()
        quickBluetoothStatus.text = status
        val active = status == "Bluetooth aktif"
        quickBluetoothStatus.setTextColor(if (active) 0xFF9CCBFA.toInt() else 0xFFE0E0E0.toInt())
        if (::quickBluetoothTile.isInitialized) {
            quickBluetoothTile.background = rounded(
                if (quickBluetoothTile.hasFocus()) 0xFF626262.toInt() else if (active) 0xFF0067C0.toInt() else 0xFF4A4A4A.toInt(),
                5
            )
        }
    }

    internal fun openWifiQuickPanel(fallbackAction: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                startActivity(Intent("android.settings.panel.action.WIFI"))
                closePanels()
                return
            } catch (_: Exception) {
                // Some Android TV firmware omits the compact Wi-Fi panel.
            }
        }
        openSystemAction(fallbackAction)
    }

    internal fun handleBluetoothTileClick(action: String) {
        // Minta izin baca status pada Android 12+ agar indikator aktif/nonaktif akurat.
        ensureBluetoothPermission()
        // Android 10+ menyediakan panel Bluetooth ringkas; firmware TV boleh saja tidak memilikinya.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                startActivity(Intent("android.settings.panel.action.BLUETOOTH"))
                closePanels()
                return
            } catch (_: Exception) {
                // Gunakan halaman pengaturan Bluetooth standar sebagai fallback.
            }
        }
        openSystemAction(action)
    }

    internal fun updateQuickWifiStatus() {
        if (!::quickWifiStatus.isInitialized) return
        val connected = wifiIsConnected()
        quickWifiStatus.text = wifiConnectionLabel()
        quickWifiStatus.setTextColor(if (connected) 0xFF9CCBFA.toInt() else 0xFFE0E0E0.toInt())
        if (::quickWifiTile.isInitialized) {
            quickWifiTile.background = rounded(
                if (quickWifiTile.hasFocus()) 0xFF626262.toInt() else if (connected) 0xFF0067C0.toInt() else 0xFF4A4A4A.toInt(),
                5
            )
        }
    }

    internal fun openSystemAction(action: String) {
        try {
            startActivity(Intent(action))
            closePanels()
        } catch (_: Exception) {
            Toast.makeText(this, "Halaman pengaturan khusus tidak tersedia; membuka Pengaturan Android.", Toast.LENGTH_SHORT).show()
            openSettings()
        }
    }

    private fun openSettings() {
        try { startActivity(Intent(Settings.ACTION_SETTINGS)); closePanels() }
        catch (_: Exception) { Toast.makeText(this, "Pengaturan tidak tersedia", Toast.LENGTH_SHORT).show() }
    }

    override fun onBackPressed() {
        if (activePanel != 0) closePanels() else root.requestFocus()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && movingDesktopWidgetId != null) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { moveFocusedDesktopWidget(-12, 0); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { moveFocusedDesktopWidget(12, 0); return true }
                KeyEvent.KEYCODE_DPAD_UP -> { moveFocusedDesktopWidget(0, -12); return true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { moveFocusedDesktopWidget(0, 12); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { finishMovingDesktopWidget(true); return true }
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> { finishMovingDesktopWidget(false); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) { togglePanel(1); return true }
        if (keyCode == KeyEvent.KEYCODE_SETTINGS) { togglePanel(2); return true }
        if (keyCode == KeyEvent.KEYCODE_NOTIFICATION) { togglePanel(3); return true }
        return super.onKeyDown(keyCode, event)
    }

    internal fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    internal fun focusSurface(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(2), 0xFF60AFFF.toInt())
    }

    // Acrylic-inspired panel surface: translucent layered graphite with a soft edge highlight.
    // True background blur is firmware/window dependent; this fallback remains compatible with Android 6+.
    @TargetApi(Build.VERSION_CODES.S)
    internal fun updateAcrylicBackdropBlur(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !::root.isInitialized) return
        val effect = if (enabled) {
            android.graphics.RenderEffect.createBlurEffect(
                dp(18).toFloat(), dp(18).toFloat(), android.graphics.Shader.TileMode.CLAMP
            )
        } else null
        for (index in 0 until root.childCount) {
            val child = root.getChildAt(index)
            if (child === startPanel || child === quickPanel || child === notificationPanel) continue
            child.setRenderEffect(effect)
        }
    }

    internal fun panelSurface(color: Int, radius: Int) = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(
            (color and 0x00FFFFFF) or 0xD92B2D30.toInt(),
            (color and 0x00FFFFFF) or 0xD01C1E22.toInt(),
            (color and 0x00FFFFFF) or 0xD91A1C20.toInt()
        )
    ).apply {
        cornerRadius = dp(radius.coerceAtLeast(12)).toFloat()
        setStroke(dp(1), 0x66FFFFFF)
    }
    internal fun scaledSp(value: Float): Float = LauncherState.scaledTextSize(value, uiScale)
    internal fun dp(value: Int): Int = (value * resources.displayMetrics.density * uiScale + 0.5f).toInt()
    internal fun isNotificationDateReady(): Boolean = this::notificationDate.isInitialized
    internal fun isNotificationYearReady(): Boolean = this::notificationYear.isInitialized
    internal fun isCalendarMonthTitleReady(): Boolean = this::calendarMonthTitle.isInitialized
    internal fun isCalendarGridReady(): Boolean = this::calendarGrid.isInitialized
    internal fun isStartHeadingReady(): Boolean = this::startHeading.isInitialized
    internal fun isStartContentReady(): Boolean = this::startContent.isInitialized
    internal fun isQuickWifiStatusReady(): Boolean = this::quickWifiStatus.isInitialized
    internal fun isQuickBluetoothStatusReady(): Boolean = this::quickBluetoothStatus.isInitialized
    internal fun isStartPanelReady(): Boolean = this::startPanel.isInitialized
    internal fun isQuickPanelReady(): Boolean = this::quickPanel.isInitialized
    internal fun isNotificationPanelReady(): Boolean = this::notificationPanel.isInitialized
}