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

/**
 * Panel construction, content rendering, calendar presentation and panel interaction.
 * MainActivity remains the lifecycle/state owner; these extensions keep rendering code isolated.
 */
    internal fun MainActivity.buildStartPanel() {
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
                    if (this@buildStartPanel.isStartHeadingReady()) startHeading.visibility = if (s.isNullOrBlank()) View.VISIBLE else View.GONE
                    renderStart(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE) {
                    val query = text.toString().trim()
                    if (query.isBlank()) {
                        Toast.makeText(this@buildStartPanel, "Masukkan kata kunci pencarian", Toast.LENGTH_SHORT).show()
                    } else {
                        val app = LauncherAppCatalog.matching(apps, query).firstOrNull()
                        if (app != null) launchApp(app.component) else {
                            val action = startSearchActions(query).firstOrNull()
                            if (action != null) openSystemAction(action.second)
                            else Toast.makeText(this@buildStartPanel, "Tidak ada hasil yang cocok", Toast.LENGTH_SHORT).show()
                        }
                    }
                    true
                } else false
            }
        }
        startHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@buildStartPanel).apply {
                text = "Disematkan"; textSize = scaledSp(14f); setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            }, LinearLayout.LayoutParams(0, dp(32), 1f))
            addView(TextView(this@buildStartPanel).apply {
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
        val startSize = LauncherPanelLayout.startMenu
        root.addView(startPanel, FrameLayout.LayoutParams(
            dp(startSize.widthDp), dp(startSize.heightDp), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = dp(startSize.bottomMarginDp) })
    }

    internal fun MainActivity.buildQuickPanel() {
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
                background = rounded(if (selected) 0xFF0067C0.toInt() else 0xB84A4D53.toInt(), 8)
                isFocusable = true; isClickable = true
                setOnClickListener { when (label) { "Wi-Fi" -> openWifiQuickPanel(action); "Bluetooth" -> handleBluetoothTileClick(action); "Suara" -> showVolumeControl(); else -> openSystemAction(action) } }
                setOnFocusChangeListener { v, focused ->
                    val fill = if (focused) 0xFF50565E.toInt() else if (label == "Wi-Fi" && wifiIsConnected() || label == "Bluetooth" && bluetoothConnectionLabel() == "Bluetooth aktif") 0xFF0067C0.toInt() else if (selected) 0xFF0067C0.toInt() else 0xFF4A4A4A.toInt()
                    v.background = if (focused) focusSurface(fill, 8) else rounded(fill, 8)
                }
            }
            cell.addView(ImageView(this).apply {
                setImageResource(iconRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dp(25), dp(25)).apply { rightMargin = dp(10) })
            cell.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(this@buildQuickPanel).apply {
                    text = label; textSize = scaledSp(12f); setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                })
                addView(TextView(this@buildQuickPanel).apply {
                    text = if (label == "Wi-Fi") wifiConnectionLabel() else if (label == "Bluetooth") bluetoothConnectionLabel() else subtitle
                    textSize = scaledSp(9f)
                    setTextColor(if (label == "Wi-Fi" && wifiIsConnected()) 0xFF9CCBFA.toInt() else 0xFFE0E0E0.toInt())
                    if (label == "Wi-Fi") quickWifiStatus = this
                    if (label == "Bluetooth") quickBluetoothStatus = this
                })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            cell.layoutParams = GridLayout.LayoutParams().apply { width = dp(148); height = dp(62); setMargins(dp(4), dp(4), dp(4), dp(4)) }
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

        // Kontrol volume langsung seperti slider pada Quick Settings Windows 11.
        val audioManager = getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
        val volumeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(2), dp(8), dp(2))
            addView(TextView(this@buildQuickPanel).apply {
                text = "Volume"
                textSize = scaledSp(11f)
                setTextColor(Color.WHITE)
                minWidth = dp(58)
            })
            addView(SeekBar(this@buildQuickPanel).apply {
                quickVolumeSlider = this
                max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                progress = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
                contentDescription = "Atur volume media"
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                        if (fromUser) audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0)
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
                })
            }, LinearLayout.LayoutParams(0, dp(34), 1f))
            addView(taskButton("♫", "Buka pengaturan suara") {
                openSystemAction(Settings.ACTION_SOUND_SETTINGS)
            }, LinearLayout.LayoutParams(dp(34), dp(34)))
        }
        quickPanel.addView(volumeRow, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(4) })

        // Kecerahan layar: memerlukan izin WRITE_SETTINGS dari Android.
        val canWriteBrightness = Settings.System.canWrite(this)
        val brightnessRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(2), dp(8), dp(2))
            val brightnessLabel = TextView(this@buildQuickPanel).apply {
                quickBrightnessLabel = this
                text = if (canWriteBrightness) "Kecerahan" else "Izinkan kecerahan"
                textSize = scaledSp(10f)
                setTextColor(Color.WHITE)
                minWidth = dp(88)
                isFocusable = true
                setOnClickListener {
                    if (!Settings.System.canWrite(this@buildQuickPanel)) {
                        try {
                            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                                data = Uri.parse("package:$packageName")
                            })
                        } catch (_: Exception) {
                            Toast.makeText(this@buildQuickPanel, "Izin kecerahan tidak tersedia pada perangkat ini", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            addView(brightnessLabel)
            addView(SeekBar(this@buildQuickPanel).apply {
                quickBrightnessSlider = this
                max = 255
                progress = try {
                    Settings.System.getInt(this@buildQuickPanel.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128).coerceIn(1, 255)
                } catch (_: Exception) { 128 }
                isEnabled = canWriteBrightness
                contentDescription = "Atur kecerahan layar"
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                        if (fromUser && Settings.System.canWrite(this@buildQuickPanel)) {
                            try {
                                Settings.System.putInt(this@buildQuickPanel.contentResolver, Settings.System.SCREEN_BRIGHTNESS, progress.coerceAtLeast(1))
                            } catch (_: Exception) {
                                Toast.makeText(this@buildQuickPanel, "Kecerahan tidak dapat diubah oleh firmware ini", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
                })
            }, LinearLayout.LayoutParams(0, dp(34), 1f))
        }
        quickPanel.addView(brightnessRow, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(2) })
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
        val quickSize = LauncherPanelLayout.quickSettings
        root.addView(quickPanel, FrameLayout.LayoutParams(
            dp(quickSize.widthDp), quickSize.heightDp, Gravity.BOTTOM or Gravity.END
        ).apply {
            rightMargin = dp(quickSize.rightMarginDp)
            bottomMargin = dp(quickSize.bottomMarginDp)
        })
    }

    internal fun MainActivity.buildNotificationPanel() {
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
        notificationHeader.addView(taskButton("×", "Hapus semua notifikasi aktif") {
            AlertDialog.Builder(this)
                .setTitle("Hapus semua notifikasi?")
                .setMessage("Semua notifikasi aktif perangkat akan ditutup dan dihapus dari panel.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus semua") { _, _ ->
                    if (LauncherNotificationListener.clearAllNotifications()) {
                        refreshNotifications()
                    } else {
                        Toast.makeText(this, "Akses notifikasi belum tersambung", Toast.LENGTH_SHORT).show()
                    }
                }.show()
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
        val notificationSize = LauncherPanelLayout.notificationCenter
        root.addView(notificationPanel, FrameLayout.LayoutParams(
            dp(notificationSize.widthDp),
            dp(notificationSize.heightDp),
            Gravity.BOTTOM or Gravity.END
        ).apply {
            rightMargin = dp(notificationSize.rightMarginDp)
            bottomMargin = dp(notificationSize.bottomMarginDp)
        })
        refreshNotifications()
    }

    internal fun MainActivity.updateNotificationDate() {
        if (!isNotificationDateReady() || !isNotificationYearReady()) return
        val now = Date()
        notificationDate.text = SimpleDateFormat("EEEE, d MMMM", Locale("id", "ID")).format(now)
        notificationYear.text = SimpleDateFormat("yyyy", Locale("id", "ID")).format(now)
    }

    internal fun MainActivity.buildCalendar(): View {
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

    internal fun MainActivity.renderCalendarMonth() {
        if (!isCalendarMonthTitleReady() || !isCalendarGridReady()) return
        val today = Calendar.getInstance()
        val month = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, calendarMonthOffset)
        }
        calendarMonthTitle.text = SimpleDateFormat("MMMM yyyy", Locale("id", "ID")).format(month.time)
        calendarGrid.removeAllViews()
        listOf("Sn", "Sl", "Rb", "Km", "Jm", "Sb", "Mg").forEach {
            calendarGrid.addView(calendarCell(it, false, true))
        }
        CalendarGridModel.cells(month, today, selectedCalendarDateMillis).forEach { cell ->
            val date = cell.date
            calendarGrid.addView(
                calendarCell(
                    cell.day?.toString() ?: "",
                    cell.isToday,
                    date = date,
                    selected = cell.isSelected
                )
            )
        }
    }

    internal fun MainActivity.calendarCell(value: String, today: Boolean, heading: Boolean = false, date: Calendar? = null, selected: Boolean = false) = TextView(this).apply {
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
                Toast.makeText(this@calendarCell, selected, Toast.LENGTH_SHORT).show()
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

    internal fun MainActivity.renderStart(query: String) {
        if (!isStartContentReady()) return
        startContent.removeAllViews()
        val found = LauncherAppCatalog.matching(apps, query)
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
                addView(TextView(this@renderStart).apply {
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

    internal fun MainActivity.startSearchActions(query: String): List<Pair<String, String>> =
        StartMenuSearchModel.matchingActions(query)

    internal fun MainActivity.section(value: String) = TextView(this).apply {
        text = value; textSize = scaledSp(14f); setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(10), 0, dp(6))
    }

    internal fun MainActivity.appTile(app: LauncherAppEntry, width: Int): View {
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

    internal fun MainActivity.togglePanel(which: Int) {
        panelAnimationGeneration++
        listOf(startPanel, quickPanel, notificationPanel).forEach { panel ->
            panel.animate().cancel()
            panel.alpha = 1f
            panel.translationY = 0f
        }
        activePanel = LauncherPanelState.toggle(activePanel, which)
        updateAcrylicBackdropBlur(activePanel != LauncherPanelState.CLOSED)
        startPanel.visibility = if (LauncherPanelState.isVisible(LauncherPanelState.START, activePanel)) View.VISIBLE else View.GONE
        quickPanel.visibility = if (LauncherPanelState.isVisible(LauncherPanelState.QUICK_SETTINGS, activePanel)) View.VISIBLE else View.GONE
        notificationPanel.visibility = if (LauncherPanelState.isVisible(LauncherPanelState.NOTIFICATIONS, activePanel)) View.VISIBLE else View.GONE
        when (activePanel) {
            1 -> animatePanelIn(startPanel)
            2 -> animatePanelIn(quickPanel)
            3 -> animatePanelIn(notificationPanel)
        }
        when (activePanel) {
            1 -> { search.setText(""); renderStart(""); search.requestFocus() }
            2 -> {
                if (isQuickWifiStatusReady()) updateQuickWifiStatus()
                ensureBluetoothPermission()
                if (isQuickBluetoothStatusReady()) updateQuickBluetoothStatus()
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

    internal fun MainActivity.animatePanelIn(panel: View) {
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

    internal fun MainActivity.closePanels() {
        val animationGeneration = ++panelAnimationGeneration
        activePanel = 0
        handler.removeCallbacks(notificationRefreshTask)
        val visiblePanels = listOfNotNull(
            if (isStartPanelReady() && startPanel.visibility == View.VISIBLE) startPanel else null,
            if (isQuickPanelReady() && quickPanel.visibility == View.VISIBLE) quickPanel else null,
            if (isNotificationPanelReady() && notificationPanel.visibility == View.VISIBLE) notificationPanel else null
        )
        if (visiblePanels.isEmpty()) {
            updateAcrylicBackdropBlur(false)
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
                    if (activePanel == 0 && visiblePanels.all { it.visibility != View.VISIBLE }) {
                        updateAcrylicBackdropBlur(false)
                        root.requestFocus()
                    }
                }
                .start()
        }
    }