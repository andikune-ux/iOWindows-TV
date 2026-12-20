package dev.andikune.iowindowstv

import android.app.Activity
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
    private lateinit var root: FrameLayout
    private lateinit var appGrid: GridLayout
    private lateinit var desktopWidgets: FrameLayout
    private lateinit var startPanel: LinearLayout
    private lateinit var startContent: LinearLayout
    private lateinit var startScroll: ScrollView
    private lateinit var startHeading: View
    private lateinit var quickPanel: LinearLayout
    private lateinit var quickWifiStatus: TextView
    private lateinit var quickWifiTile: View
    private lateinit var quickBluetoothStatus: TextView
    private lateinit var quickBluetoothTile: View
    private lateinit var quickBatteryStatus: TextView
    private val bluetoothPermissionRequest = 4103
    private lateinit var notificationPanel: LinearLayout
    private lateinit var notificationList: LinearLayout
    private lateinit var notificationAccessButton: TextView
    private lateinit var calendarMonthTitle: TextView
    private lateinit var calendarGrid: GridLayout
    private lateinit var notificationDate: TextView
    private lateinit var notificationYear: TextView
    private var calendarMonthOffset = 0
    private var selectedCalendarDateMillis: Long? = null
    private lateinit var search: EditText
    private lateinit var clock: TextView
    private lateinit var taskbarApps: LinearLayout
    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())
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
    private val apps = mutableListOf<AppEntry>()
    private val pinned = linkedSetOf<String>()
    private val recent = linkedSetOf<String>()
    private var activePanel = 0 // 0 closed, 1 Start, 2 Quick Settings, 3 Notification Center
    private var movingDesktopWidgetId: String? = null
    private var movingDesktopWidgetOriginal = Pair(0, 0)
    private var panelAnimationGeneration = 0
    private var wallpaper = 0
    private var defaultWallpaperBitmap: android.graphics.Bitmap? = null
    private var uiScale = 1f
    private var customWallpaperUri: Uri? = null
    private val wallpaperPickerRequest = 4102
    private data class AppEntry(val label: String, val pkg: String, val icon: android.graphics.drawable.Drawable, val component: ComponentName)
    private val wallpaperLabels = arrayOf("Windows 11 Bloom")
    private val notificationRefreshTask = object : Runnable {
        override fun run() {
            if (activePanel == 3) {
                refreshNotifications()
                handler.postDelayed(this, 3_000L)
            }
        }
    }
    private val clockTask = object : Runnable {
        override fun run() {
            if (::clock.isInitialized) clock.text = SimpleDateFormat("HH:mm\ndd MMM", Locale.getDefault()).format(Date())
            updateDesktopClockWidgets()
            updateNotificationDate()
            handler.postDelayed(this, 1_000L)
        }
    }

    private fun clockWidgetText(template: Int, date: Date = Date()): String {
        val locale = Locale("id", "ID")
        val dateLong = SimpleDateFormat("EEEE, d MMMM yyyy", locale).format(date)
        val dateShort = SimpleDateFormat("EEE, d MMM yyyy", locale).format(date)
        val time24 = SimpleDateFormat("HH:mm:ss", locale).format(date)
        val timeShort = SimpleDateFormat("HH:mm", locale).format(date)
        return when (template.coerceIn(0, 5)) {
            0 -> timeShort
            1 -> "$dateLong\n$time24"
            2 -> "$dateLong\n$timeShort"
            3 -> "$time24\n$dateLong"
            4 -> "$dateShort · $timeShort"
            else -> SimpleDateFormat("hh:mm:ss a", locale).format(date) + "\n" + dateLong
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
                    "clock-widget-value" -> row.text = clockWidgetText(prefs.getInt("desktop_widget_clock_template", 0))
                    "calendar-widget-value" -> row.text = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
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
            background = wallpaperBackground()
        }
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

    private fun showRecentApps() {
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

    private fun windowsTaskbarIcon(fileName: String): android.graphics.drawable.Drawable? {
        if (taskbarIconCache.containsKey(fileName)) return taskbarIconCache[fileName]
        val drawable = runCatching {
            val bytes = assets.open("windows11/$fileName.ico").use { it.readBytes() }
            fun u16(offset: Int): Int =
                (bytes[offset].toInt() and 0xff) or ((bytes[offset + 1].toInt() and 0xff) shl 8)
            fun u32(offset: Int): Long =
                (u16(offset).toLong() and 0xffffL) or ((u16(offset + 2).toLong() and 0xffffL) shl 16)
            if (bytes.size < 22 || u16(0) != 0 || u16(2) != 1) return@runCatching null
            val count = u16(4).coerceAtMost((bytes.size - 6) / 16)
            val frames = (0 until count).map { index ->
                val offset = 6 + index * 16
                val width = (bytes[offset].toInt() and 0xff).let { if (it == 0) 256 else it }
                val height = (bytes[offset + 1].toInt() and 0xff).let { if (it == 0) 256 else it }
                Triple(width * height, u32(offset + 8), u32(offset + 12))
            }.sortedByDescending { it.first }
            val bitmap = frames.firstNotNullOfOrNull { frame ->
                val start = frame.third
                val length = frame.second
                if (start > Int.MAX_VALUE || length > Int.MAX_VALUE ||
                    start + length > bytes.size || length <= 0L
                ) null else BitmapFactory.decodeByteArray(bytes, start.toInt(), length.toInt())
            }
            bitmap?.let { BitmapDrawable(resources, it) }
        }.getOrNull()
        taskbarIconCache[fileName] = drawable
        return drawable
    }

    private fun resizePanelsForDisplay() {
        val widthDp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()
        val heightDp = (resources.displayMetrics.heightPixels / resources.displayMetrics.density).toInt()
        val horizontalMargin = 28
        val verticalMargin = 78
        val availableWidth = (widthDp - horizontalMargin * 2).coerceAtLeast(1)
        val availableHeight = (heightDp - verticalMargin).coerceAtLeast(1)
        startPanel.layoutParams = (startPanel.layoutParams as FrameLayout.LayoutParams).apply {
            width = dp(minOf(640, availableWidth))
            height = dp(minOf(620, availableHeight))
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(56)
        }
        quickPanel.layoutParams = (quickPanel.layoutParams as FrameLayout.LayoutParams).apply {
            width = dp(minOf(350, availableWidth))
            bottomMargin = dp(56); rightMargin = dp(12)
        }
        notificationPanel.layoutParams = (notificationPanel.layoutParams as FrameLayout.LayoutParams).apply {
            width = dp(minOf(390, availableWidth))
            height = dp(minOf(560, availableHeight))
            bottomMargin = dp(56); rightMargin = dp(12)
        }
    }

    private fun buildStartPanel() {
        startPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(26), dp(22), dp(26), dp(18))
            background = panelSurface(0xE82B2D30.toInt(), 8)
            visibility = View.GONE
            elevation = dp(22).toFloat()
        }
        search = EditText(this).apply {
            hint = "Cari aplikasi atau pengaturan"
            textSize = scaledSp(14f)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setTextColor(Color.WHITE)
            setHintTextColor(0xFFB7B7B7.toInt())
            background = rounded(0xFF3A3A3A.toInt(), 5)
            setPadding(dp(16), 0, dp(16), 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (::startHeading.isInitialized) startHeading.visibility = if (s.isNullOrBlank()) View.VISIBLE else View.GONE
                    renderStart(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE) {
                    val query = text.toString().trim()
                    if (query.isBlank()) {
                        Toast.makeText(this@MainActivity, "Masukkan kata kunci pencarian", Toast.LENGTH_SHORT).show()
                    } else {
                        val app = apps.firstOrNull { it.label.contains(query, true) }
                        if (app != null) launchApp(app.component) else {
                            val action = startSearchActions(query).firstOrNull()
                            if (action != null) openSystemAction(action.second)
                            else Toast.makeText(this@MainActivity, "Tidak ada hasil yang cocok", Toast.LENGTH_SHORT).show()
                        }
                    }
                    true
                } else false
            }
        }
        startHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = "Disematkan"; textSize = scaledSp(14f); setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            }, LinearLayout.LayoutParams(0, dp(32), 1f))
            addView(TextView(this@MainActivity).apply {
                text = "Semua aplikasi  ›"; textSize = scaledSp(11f); setTextColor(0xFFE4E4E4.toInt())
                gravity = Gravity.CENTER; setPadding(dp(10), 0, dp(10), 0)
                isFocusable = true; isClickable = true
                background = rounded(0x003A3D42, 6)
                setOnClickListener {
                    search.setText("")
                    startScroll.post { startScroll.smoothScrollTo(0, startContent.height) }
                }
                setOnFocusChangeListener { view, focused ->
                    view.background = if (focused) focusSurface(0xFF45494F.toInt(), 6) else rounded(0x003A3D42, 6)
                }
            }, LinearLayout.LayoutParams(-2, dp(30)))
        }
        startPanel.addView(search, LinearLayout.LayoutParams(-1, dp(42)).apply { bottomMargin = dp(12) })
        startPanel.addView(startHeading, LinearLayout.LayoutParams(-1, dp(34)).apply { bottomMargin = dp(4) })
        startContent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        startScroll = ScrollView(this).apply { isFillViewport = true; addView(startContent) }
        startPanel.addView(startScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(3), dp(5), dp(3)); background = rounded(0xFF353535.toInt(), 4)
        }
        footer.isFocusable = true
        footer.isClickable = true
        footer.contentDescription = "Buka pengaturan dan informasi iOWindows TV"
        footer.setOnClickListener { showLauncherSettings() }
        footer.setOnFocusChangeListener { view, focused ->
            view.background = rounded(if (focused) 0xFF4A5665.toInt() else 0xFF353535.toInt(), 4)
        }
        footer.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_start_user)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(26), dp(26)).apply { rightMargin = dp(6) })
        footer.addView(TextView(this).apply {
            text = "iOWindows TV"; textSize = scaledSp(12f); setTextColor(Color.WHITE); gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, dp(40), 1f))
        footer.addView(taskButton("⏻", "Menu daya") { showPowerMenu() }, LinearLayout.LayoutParams(dp(42), dp(40)))
        startPanel.addView(footer, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(10) })
        root.addView(startPanel, FrameLayout.LayoutParams(dp(640), dp(620), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(56) })
    }

    private fun buildQuickPanel() {
        quickPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(14))
            background = panelSurface(0xE82B2D30.toInt(), 8); visibility = View.GONE; elevation = dp(24).toFloat()
        }
        val quickHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(panelTitle("Pengaturan cepat"), LinearLayout.LayoutParams(0, dp(32), 1f))
            addView(taskButton("⚙", "Buka pengaturan perangkat") {
                openSystemAction(Settings.ACTION_SETTINGS)
            }, LinearLayout.LayoutParams(dp(34), dp(32)))
        }
        quickPanel.addView(quickHeading)
        val quickTiles = GridLayout(this).apply { columnCount = 2; useDefaultMargins = false }
        fun quickTile(label: String, subtitle: String, action: String, iconRes: Int, selected: Boolean = false) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(7), dp(8), dp(6))
                background = rounded(if (selected) 0xFF0067C0.toInt() else 0xFF4A4A4A.toInt(), 5)
                isFocusable = true; isClickable = true
                setOnClickListener { when (label) { "Bluetooth" -> handleBluetoothTileClick(action); "Suara" -> showVolumeControl(); else -> openSystemAction(action) } }
                setOnFocusChangeListener { v, focused ->
                    val fill = if (focused) 0xFF50565E.toInt() else if (label == "Wi-Fi" && wifiIsConnected() || label == "Bluetooth" && bluetoothConnectionLabel() == "Bluetooth aktif") 0xFF0067C0.toInt() else if (selected) 0xFF0067C0.toInt() else 0xFF4A4A4A.toInt()
                    v.background = if (focused) focusSurface(fill, 5) else rounded(fill, 5)
                }
            }
            cell.addView(ImageView(this).apply {
                setImageResource(iconRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dp(25), dp(25)).apply { rightMargin = dp(10) })
            cell.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(this@MainActivity).apply {
                    text = label; textSize = scaledSp(12f); setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                })
                addView(TextView(this@MainActivity).apply {
                    text = if (label == "Wi-Fi") wifiConnectionLabel() else if (label == "Bluetooth") bluetoothConnectionLabel() else subtitle
                    textSize = scaledSp(9f)
                    setTextColor(if (label == "Wi-Fi" && wifiIsConnected()) 0xFF9CCBFA.toInt() else 0xFFE0E0E0.toInt())
                    if (label == "Wi-Fi") quickWifiStatus = this
                    if (label == "Bluetooth") quickBluetoothStatus = this
                })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            cell.layoutParams = GridLayout.LayoutParams().apply { width = dp(148); height = dp(58); setMargins(dp(3), dp(3), dp(3), dp(3)) }
            if (label == "Wi-Fi") quickWifiTile = cell
            if (label == "Bluetooth") quickBluetoothTile = cell
            quickTiles.addView(cell)
        }
        quickTile("Wi-Fi", "Jaringan nirkabel", Settings.ACTION_WIFI_SETTINGS, R.drawable.ic_quick_wifi)
        quickTile("Bluetooth", "Perangkat terdekat", Settings.ACTION_BLUETOOTH_SETTINGS, R.drawable.ic_quick_bluetooth)
        quickTile("Tampilan", "Layar dan resolusi", Settings.ACTION_DISPLAY_SETTINGS, R.drawable.ic_quick_display)
        quickTile("Suara", "Output audio", Settings.ACTION_SOUND_SETTINGS, R.drawable.ic_quick_volume)
        quickTile("Aksesibilitas", "Kontrol dan akses", Settings.ACTION_ACCESSIBILITY_SETTINGS, R.drawable.ic_quick_accessibility)
        quickTile("Aplikasi", "Kelola aplikasi", Settings.ACTION_APPLICATION_SETTINGS, R.drawable.ic_quick_apps)
        quickPanel.addView(quickTiles, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        quickPanel.addView(TextView(this).apply {
            text = "▰  " + batteryStatusLabel() + "   ›"
            textSize = scaledSp(10f)
            setTextColor(0xFFE0E0E0.toInt())
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(8), dp(5))
            background = rounded(0x334A4A4A, 5)
            isFocusable = true
            isClickable = true
            contentDescription = "Buka informasi baterai dan pengaturan daya"
            setOnClickListener { showBatteryOptions() }
            quickBatteryStatus = this
        }, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin = dp(5) })
        quickPanel.addView(View(this).apply { setBackgroundColor(0x44FFFFFF) }, LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(10); bottomMargin = dp(8) })
        quickPanel.addView(TextView(this).apply {
            text = "Pengaturan perangkat  ⚙"; textSize = scaledSp(10f); setTextColor(0xFFE0E0E0.toInt())
            gravity = Gravity.CENTER_VERTICAL; isFocusable = true; setOnClickListener { openSystemAction(Settings.ACTION_SETTINGS) }
        }, LinearLayout.LayoutParams(-1, dp(28)))
        root.addView(quickPanel, FrameLayout.LayoutParams(dp(360), -2, Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = dp(90); bottomMargin = dp(88)
        })
    }

    private fun buildNotificationPanel() {
        notificationPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(14))
            background = panelSurface(0xE82B2D30.toInt(), 8); visibility = View.GONE; elevation = dp(24).toFloat()
        }
        notificationDate = TextView(this).apply {
            textSize = scaledSp(15f); setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        }
        notificationYear = TextView(this).apply {
            textSize = scaledSp(11f); setTextColor(0xFFCDCDCD.toInt()); setPadding(0, dp(2), 0, dp(8))
        }
        notificationPanel.addView(notificationDate)
        notificationPanel.addView(notificationYear)
        updateNotificationDate()
        notificationPanel.addView(buildCalendar())
        val notificationHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        notificationHeader.addView(panelTitle("Notifikasi"), LinearLayout.LayoutParams(0, -2, 1f))
        notificationHeader.addView(taskButton("×", "Hapus riwayat notifikasi") {
            getSharedPreferences("launcher_notifications", MODE_PRIVATE).edit()
                .putString("items", "[]").apply()
            refreshNotifications()
        }, LinearLayout.LayoutParams(dp(42), dp(38)))
        notificationPanel.addView(notificationHeader)
        notificationList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val notificationScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(notificationList)
        }
        notificationPanel.addView(notificationScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        notificationAccessButton = taskButton("Aktifkan akses notifikasi", "Buka pengaturan akses notifikasi") {
            openSystemAction(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }.apply { textSize = scaledSp(12f); setTextColor(Color.WHITE) }
        notificationPanel.addView(notificationAccessButton, LinearLayout.LayoutParams(-1, dp(42)))
        updateNotificationAccessButton()
        root.addView(notificationPanel, FrameLayout.LayoutParams(dp(390), dp(570), Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = dp(90); bottomMargin = dp(88)
        })
        refreshNotifications()
    }

    private fun updateNotificationDate() {
        if (!::notificationDate.isInitialized || !::notificationYear.isInitialized) return
        val now = Date()
        notificationDate.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now)
        notificationYear.text = SimpleDateFormat("yyyy", Locale.getDefault()).format(now)
    }

    private fun buildCalendar(): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(8))
        }
        val monthHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        calendarMonthTitle = TextView(this).apply {
            textSize = scaledSp(14f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
        }
        fun monthButton(symbol: String, description: String, delta: Int): TextView =
            TextView(this).apply {
                text = symbol
                textSize = scaledSp(21f)
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                contentDescription = description
                isFocusable = true
                isClickable = true
                background = rounded(0x003A3D42, 6)
                setOnClickListener {
                    calendarMonthOffset = (calendarMonthOffset + delta).coerceIn(-120, 120)
                    renderCalendarMonth()
                }
                setOnFocusChangeListener { view, focused ->
                    view.background = if (focused) focusSurface(0xFF45494F.toInt(), 6) else rounded(0x003A3D42, 6)
                }
            }
        monthHeader.addView(calendarMonthTitle, LinearLayout.LayoutParams(0, dp(36), 1f))
        monthHeader.addView(monthButton("‹", "Bulan sebelumnya", -1), LinearLayout.LayoutParams(dp(36), dp(36)))
        monthHeader.addView(monthButton("›", "Bulan berikutnya", 1), LinearLayout.LayoutParams(dp(36), dp(36)))
        calendarGrid = GridLayout(this).apply {
            columnCount = 7
            useDefaultMargins = false
        }
        container.addView(monthHeader, LinearLayout.LayoutParams(-1, dp(36)))
        container.addView(calendarGrid, LinearLayout.LayoutParams(-1, -2))
        renderCalendarMonth()
        return container
    }

    private fun renderCalendarMonth() {
        if (!::calendarMonthTitle.isInitialized || !::calendarGrid.isInitialized) return
        val today = Calendar.getInstance()
        val month = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, calendarMonthOffset)
        }
        calendarMonthTitle.text = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(month.time)
        calendarGrid.removeAllViews()
        listOf("Sn", "Sl", "Rb", "Km", "Jm", "Sb", "Mg").forEach {
            calendarGrid.addView(calendarCell(it, false, true))
        }
        val offset = (month.get(Calendar.DAY_OF_WEEK) + 5) % 7
        repeat(offset) { calendarGrid.addView(calendarCell("", false)) }
        val selectedDate = selectedCalendarDateMillis?.let { Calendar.getInstance().apply { timeInMillis = it } }
        for (day in 1..month.getActualMaximum(Calendar.DAY_OF_MONTH)) {
            val isToday = month.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
                month.get(Calendar.MONTH) == today.get(Calendar.MONTH) &&
                day == today.get(Calendar.DAY_OF_MONTH)
            val dayDate = (month.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, day) }
            val isSelected = selectedDate != null &&
                selectedDate.get(Calendar.YEAR) == dayDate.get(Calendar.YEAR) &&
                selectedDate.get(Calendar.MONTH) == dayDate.get(Calendar.MONTH) &&
                selectedDate.get(Calendar.DAY_OF_MONTH) == dayDate.get(Calendar.DAY_OF_MONTH)
            calendarGrid.addView(calendarCell(day.toString(), isToday, date = dayDate, selected = isSelected))
        }
    }

    private fun calendarCell(value: String, today: Boolean, heading: Boolean = false, date: Calendar? = null, selected: Boolean = false) = TextView(this).apply {
        text = value; textSize = scaledSp(if (heading) 9f else 10f); gravity = Gravity.CENTER
        setTextColor(when { today || date != null -> Color.WHITE; heading -> 0xFFBDBDBD.toInt(); else -> 0xFFE6E6E6.toInt() })
        if (today) background = rounded(0xFF0067C0.toInt(), 18)
        if (selected) {
            background = rounded(0xFF2D7DCE.toInt(), 18)
            tag = "selected-calendar-day"
        }
        if (date != null) {
            isFocusable = true
            isClickable = true
            contentDescription = SimpleDateFormat("EEEE, d MMMM yyyy", Locale("id", "ID")).format(date.time)
            setOnClickListener {
                selectedCalendarDateMillis = date.timeInMillis
                prefs.edit().putLong("calendar_selected_date", date.timeInMillis).apply()
                val selected = SimpleDateFormat("EEEE, d MMMM yyyy", Locale("id", "ID")).format(date.time)
                Toast.makeText(this@MainActivity, selected, Toast.LENGTH_SHORT).show()
                for (index in 0 until calendarGrid.childCount) {
                    val cell = calendarGrid.getChildAt(index)
                    if (cell is TextView && cell.tag == "selected-calendar-day") {
                        val wasToday = cell.contentDescription == SimpleDateFormat("EEEE, d MMMM yyyy", Locale("id", "ID")).format(Calendar.getInstance().time)
                        cell.background = if (wasToday) rounded(0xFF0067C0.toInt(), 18) else null
                        cell.tag = null
                    }
                }
                tag = "selected-calendar-day"
                background = rounded(0xFF2D7DCE.toInt(), 18)
            }
            setOnFocusChangeListener { view, focused ->
                if (focused) view.background = focusSurface(0xFF45494F.toInt(), 18)
                else if (view.tag != "selected-calendar-day") view.background = if (today) rounded(0xFF0067C0.toInt(), 18) else null
            }
        }
        layoutParams = GridLayout.LayoutParams().apply { width = dp(36); height = dp(if (heading) 24 else 30) }
    }

    private fun panelTitle(value: String) = TextView(this).apply {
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
        apps.clear()
        results.forEach { result ->
            val info = result.activityInfo
            if (info.packageName != packageName) apps.add(AppEntry(info.loadLabel(pm).toString(), info.packageName, info.loadIcon(pm), ComponentName(info.packageName, info.name)))
        }
        apps.sortBy { it.label.lowercase(Locale.getDefault()) }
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
        val favorites = pinned.mapNotNull { pkg -> apps.firstOrNull { it.pkg == pkg } }
        val shown = (if (favorites.isEmpty()) apps else favorites).take(18)
        shown.forEach { appGrid.addView(desktopAppTile(it)) }
        if (shown.isEmpty()) appGrid.addView(TextView(this).apply {
            text = "Tidak ada aplikasi"
            textSize = scaledSp(10f)
            setTextColor(Color.WHITE)
        })
    }

    private fun desktopAppTile(app: AppEntry): View {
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

    private fun renderStart(query: String) {
        if (!::startContent.isInitialized) return
        startContent.removeAllViews()
        val matchingLabels = LauncherState.filterLabels(apps.map { it.label }, query).toSet()
        val found = apps.filter { matchingLabels.contains(it.label) }
        if (query.isBlank()) {
            val favGrid = GridLayout(this).apply { columnCount = 6; useDefaultMargins = false }
            val favorites = pinned.mapNotNull { pkg -> found.firstOrNull { it.pkg == pkg } }
            if (favorites.isEmpty()) favGrid.addView(TextView(this).apply {
                text = "Tekan lama aplikasi untuk menyematkannya."; textSize = scaledSp(12f)
                setTextColor(0xFFB8C5D8.toInt()); setPadding(dp(8), dp(12), 0, dp(12))
            }, GridLayout.LayoutParams().apply { width = dp(610); height = dp(50) })
            else favorites.take(18).forEach { favGrid.addView(appTile(it, 88)) }
            startContent.addView(favGrid)
            val recommendedHeading = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(section("Direkomendasikan"), LinearLayout.LayoutParams(0, dp(36), 1f))
                addView(TextView(this@MainActivity).apply {
                    text = "Lihat riwayat  ›"; textSize = scaledSp(10f); setTextColor(0xFFE0E0E0.toInt()); gravity = Gravity.CENTER
                    isFocusable = true; isClickable = true
                    setOnClickListener { showRecentApps() }
                    setOnFocusChangeListener { view, focused ->
                        view.background = if (focused) focusSurface(0xFF45494F.toInt(), 6) else null
                    }
                }, LinearLayout.LayoutParams(-2, dp(32)))
            }
            startContent.addView(recommendedHeading)
            val recentGrid = GridLayout(this).apply { columnCount = 3 }
            val recentApps = recent.toList().asReversed().mapNotNull { pkg -> apps.firstOrNull { it.pkg == pkg } }.take(5)
            recentApps.forEach { recentGrid.addView(appTile(it, 88)) }
            if (recentApps.isEmpty()) startContent.addView(TextView(this).apply {
                text = "Aplikasi yang baru dibuka muncul di sini."; textSize = scaledSp(11f)
                setTextColor(0xFFB8C5D8.toInt())
            }) else startContent.addView(recentGrid)
            startContent.addView(section("Semua aplikasi"))
        } else startContent.addView(section("Hasil pencarian"))
        val all = GridLayout(this).apply { columnCount = 5 }
        found.forEach { all.addView(appTile(it, 116)) }
        if (query.isNotBlank()) {
            val actions = startSearchActions(query)
            if (actions.isNotEmpty()) {
                startContent.addView(section("Pengaturan dan tindakan"))
                actions.forEach { (label, action) ->
                    val row = TextView(this).apply {
                        text = "⚙  $label  ›"
                        textSize = scaledSp(12f)
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(12), 0, dp(12), 0)
                        background = rounded(0xFF3A3D42.toInt(), 6)
                        isFocusable = true
                        isClickable = true
                        setOnClickListener { openSystemAction(action) }
                        setOnFocusChangeListener { view, focused ->
                            view.background = rounded(if (focused) 0xFF505B69.toInt() else 0xFF3A3D42.toInt(), 6)
                        }
                    }
                    startContent.addView(row, LinearLayout.LayoutParams(-1, dp(42)).apply { bottomMargin = dp(4) })
                }
            }
        }
        if (found.isNotEmpty()) startContent.addView(all)
        if (found.isEmpty() && (query.isBlank() || startSearchActions(query).isEmpty())) startContent.addView(TextView(this).apply {
            text = "Tidak ada aplikasi atau pengaturan yang cocok."; textSize = scaledSp(13f); setTextColor(Color.WHITE)
        })
    }

    private fun startSearchActions(query: String): List<Pair<String, String>> {
        if (query.isBlank()) return emptyList()
        val actions = listOf(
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
        return actions.filter { it.first.contains(query, ignoreCase = true) }
    }

    private fun section(value: String) = TextView(this).apply {
        text = value; textSize = scaledSp(14f); setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(10), 0, dp(6))
    }

    private fun appTile(app: AppEntry, width: Int): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; isFocusable = true; isClickable = true
            background = rounded(0x00404040, 5); setPadding(dp(4), dp(6), dp(4), dp(6))
            setOnClickListener { launchApp(app.component) }
            setOnLongClickListener { showAppActions(app); true }
            setOnFocusChangeListener { v, f ->
                v.background = if (f) focusSurface(0xFF45494F.toInt(), 5) else rounded(0x00404040, 5)
                v.scaleX = if (f) 1.045f else 1f; v.scaleY = if (f) 1.045f else 1f
            }
        }
        tile.addView(ImageView(this).apply {
            setImageDrawable(app.icon); scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(34), dp(34)))
        tile.addView(TextView(this).apply {
            text = app.label; textSize = scaledSp(10f); maxLines = 2; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); setPadding(0, dp(6), 0, 0)
        }, LinearLayout.LayoutParams(-1, -2))
        tile.layoutParams = ViewGroup.LayoutParams(dp(width), dp(96))
        return tile
    }

    private fun showAppActions(app: AppEntry) {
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
                "clock" -> clockWidgetText(prefs.getInt("desktop_widget_clock_template", 0))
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

    private fun showLauncherSettings() {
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
        if (wallpaper == 0) {
            val bitmap = defaultWallpaperBitmap ?: runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                assets.open("windows11/wallpaper-bloom.jpg").use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                var sample = 1
                while (bounds.outWidth / sample > 1920 || bounds.outHeight / sample > 1200) sample *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                assets.open("windows11/wallpaper-bloom.jpg").use {
                    BitmapFactory.decodeStream(it, null, options)
                }
            }.getOrNull()
            if (bitmap != null) {
                defaultWallpaperBitmap = bitmap
                return BitmapDrawable(resources, bitmap).apply { gravity = Gravity.FILL }
            }
        }
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF183E63.toInt(), 0xFF10131D.toInt(), 0xFF20243D.toInt())
        )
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
                    root.background = wallpaperBackground()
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
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStream = contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Stream wallpaper tidak tersedia")
            boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IllegalStateException("Berkas wallpaper tidak valid")
            }
            val options = BitmapFactory.Options()
            var sample = 1
            while (bounds.outWidth / sample > 1920 || bounds.outHeight / sample > 1080) sample *= 2
            options.inSampleSize = sample
            val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return
            root.background = BitmapDrawable(resources, bitmap).apply { gravity = Gravity.FILL }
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

    private fun showVolumeControl() {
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

    private fun showBatteryOptions() {
        AlertDialog.Builder(this)
            .setTitle("Baterai dan daya")
            .setMessage(batteryStatusLabel() + "\n\nPengaturan lanjutan dikelola oleh Android dan perangkat TV.")
            .setPositiveButton("Pengaturan daya") { _, _ ->
                openSystemAction(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun showPowerMenu() {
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

    private fun updateNotificationAccessButton() {
        if (!::notificationAccessButton.isInitialized) return
        val enabled = hasNotificationAccess()
        notificationAccessButton.text = if (enabled) "Akses notifikasi aktif · Kelola" else "Aktifkan akses notifikasi"
        notificationAccessButton.contentDescription = if (enabled) {
            "Akses notifikasi aktif. Buka pengaturan untuk mengelola."
        } else {
            "Akses notifikasi belum aktif. Buka pengaturan untuk mengaktifkan."
        }
    }

    private fun refreshNotifications() {
        if (!::notificationList.isInitialized) return
        notificationList.removeAllViews()
        val accessEnabled = hasNotificationAccess()
        val raw = getSharedPreferences("launcher_notifications", MODE_PRIVATE).getString("items", "[]") ?: "[]"
        data class NotificationEntry(val display: String, val packageName: String, val key: String)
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

    private fun togglePanel(which: Int) {
        panelAnimationGeneration++
        listOf(startPanel, quickPanel, notificationPanel).forEach { panel ->
            panel.animate().cancel()
            panel.alpha = 1f
            panel.translationY = 0f
        }
        activePanel = if (activePanel == which) 0 else which
        startPanel.visibility = if (activePanel == 1) View.VISIBLE else View.GONE
        quickPanel.visibility = if (activePanel == 2) View.VISIBLE else View.GONE
        notificationPanel.visibility = if (activePanel == 3) View.VISIBLE else View.GONE
        when (activePanel) {
            1 -> animatePanelIn(startPanel)
            2 -> animatePanelIn(quickPanel)
            3 -> animatePanelIn(notificationPanel)
        }
        when (activePanel) {
            1 -> { search.setText(""); renderStart(""); search.requestFocus() }
            2 -> {
                if (::quickWifiStatus.isInitialized) updateQuickWifiStatus()
                ensureBluetoothPermission()
                if (::quickBluetoothStatus.isInitialized) updateQuickBluetoothStatus()
                updateQuickBatteryStatus()
                (quickPanel.getChildAt(1) as? ViewGroup)?.getChildAt(0)?.requestFocus()
            }
            3 -> {
                updateNotificationDate()
                renderCalendarMonth()
                refreshNotifications()
                handler.removeCallbacks(notificationRefreshTask)
                handler.postDelayed(notificationRefreshTask, 3_000L)
                ((notificationPanel.getChildAt(2) as? ViewGroup)?.getChildAt(0) as? ViewGroup)
                    ?.getChildAt(1)?.requestFocus()
            }
            else -> handler.removeCallbacks(notificationRefreshTask).also { root.requestFocus() }
        }
    }

    private fun animatePanelIn(panel: View) {
        panel.animate().cancel()
        panel.alpha = 0f
        panel.translationY = dp(12).toFloat()
        panel.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(180L)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
    }

    private val taskbarIconCache = mutableMapOf<String, android.graphics.drawable.Drawable?>()

    private fun taskButton(symbol: String, description: String, action: () -> Unit) = TextView(this).apply {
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
        val icon = assetName?.let { windowsTaskbarIcon(it) }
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

    private fun launchApp(pkg: String) {
        val app = apps.firstOrNull { it.pkg == pkg }
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: app?.let {
            Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.LEANBACK_LAUNCHER").setComponent(it.component)
        }
        if (intent != null) launchAppIntent(pkg, intent)
        else Toast.makeText(this, "Aplikasi tidak dapat dibuka", Toast.LENGTH_SHORT).show()
    }

    private fun launchApp(component: ComponentName) {
        launchAppIntent(component.packageName, Intent(Intent.ACTION_MAIN).setComponent(component))
    }

    private fun launchAppIntent(pkg: String, intent: Intent) {
        val updatedRecent = LauncherState.appendRecent(recent, pkg)
        recent.clear(); recent.addAll(updatedRecent)
        saveState(); renderTaskbarApps()
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Aktivitas aplikasi tidak dapat dibuka", Toast.LENGTH_SHORT).show()
        }
        closePanels()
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

    private fun updateQuickBatteryStatus() {
        if (!::quickBatteryStatus.isInitialized) return
        quickBatteryStatus.visibility = if (batteryStatusAvailable()) View.VISIBLE else View.GONE
        quickBatteryStatus.text = "▰  " + batteryStatusLabel() + "   ›"
    }

    private fun batteryStatusLabel(): String {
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

    private fun wifiIsConnected(): Boolean {
        return try {
            val connectivity = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = connectivity.activeNetwork ?: return false
            val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        } catch (_: Exception) {
            false
        }
    }

    private fun wifiConnectionLabel(): String =
        if (wifiIsConnected()) "Terhubung ke jaringan Wi-Fi" else "Tidak terhubung ke Wi-Fi"


    private fun ensureBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT), bluetoothPermissionRequest)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == bluetoothPermissionRequest) updateQuickBluetoothStatus()
    }

    @Suppress("DEPRECATION")
    private fun bluetoothConnectionLabel(): String {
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

    private fun updateQuickBluetoothStatus() {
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

    private fun handleBluetoothTileClick(action: String) {
        // Membuka panel Bluetooth tidak memerlukan izin BLUETOOTH_CONNECT.
        openSystemAction(action)
    }

    private fun updateQuickWifiStatus() {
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

    private fun openSystemAction(action: String) {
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

    private fun closePanels() {
        val animationGeneration = ++panelAnimationGeneration
        activePanel = 0
        handler.removeCallbacks(notificationRefreshTask)
        val visiblePanels = listOfNotNull(
            if (::startPanel.isInitialized && startPanel.visibility == View.VISIBLE) startPanel else null,
            if (::quickPanel.isInitialized && quickPanel.visibility == View.VISIBLE) quickPanel else null,
            if (::notificationPanel.isInitialized && notificationPanel.visibility == View.VISIBLE) notificationPanel else null
        )
        if (visiblePanels.isEmpty()) {
            root.requestFocus()
            return
        }
        visiblePanels.forEach { panel ->
            panel.animate().cancel()
            panel.animate()
                .alpha(0f)
                .translationY(dp(8).toFloat())
                .setDuration(120L)
                .setInterpolator(android.view.animation.AccelerateInterpolator())
                .withEndAction {
                    if (animationGeneration != panelAnimationGeneration) return@withEndAction
                    panel.visibility = View.GONE
                    panel.alpha = 1f
                    panel.translationY = 0f
                    if (activePanel == 0 && visiblePanels.all { it.visibility != View.VISIBLE }) root.requestFocus()
                }
                .start()
        }
    }

    @Deprecated("Dipertahankan untuk kompatibilitas Android 6")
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

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    private fun focusSurface(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(2), 0xFF60AFFF.toInt())
    }

    private fun panelSurface(color: Int, radius: Int) = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(color, (color and 0x00FFFFFF) or 0xE01C1E22.toInt())
    ).apply {
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), 0x45FFFFFF)
    }
    private fun scaledSp(value: Float): Float = LauncherState.scaledTextSize(value, uiScale)
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density * uiScale + 0.5f).toInt()
}