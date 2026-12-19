package dev.andikune.iowindowstv

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.text.Editable
import android.text.TextWatcher
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private lateinit var startPanel: LinearLayout
    private lateinit var quickPanel: LinearLayout
    private lateinit var appGrid: GridLayout
    private lateinit var panelGrid: GridLayout
    private lateinit var search: EditText
    private lateinit var clock: TextView
    private var panelOpen = false
    private var quickOpen = false
    private val apps = mutableListOf<InstalledApp>()
    private val handler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            if (::clock.isInitialized) {
                clock.text = SimpleDateFormat("HH:mm  •  dd MMM", Locale.getDefault()).format(Date())
            }
            handler.postDelayed(this, 60_000L)
        }
    }

    private data class InstalledApp(
        val label: String,
        val packageName: String,
        val icon: android.graphics.drawable.Drawable
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
        buildHome()
        loadApps()
        clockTick.run()
    }

    override fun onResume() {
        super.onResume()
        if (::appGrid.isInitialized) loadApps()
    }

    override fun onDestroy() {
        handler.removeCallbacks(clockTick)
        super.onDestroy()
    }

    private fun buildHome() {
        root = FrameLayout(this).apply {
            setBackgroundColor(0xFF10131D.toInt())
            isFocusableInTouchMode = true
        }
        root.addView(View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF183E63.toInt(), 0xFF10131D.toInt(), 0xFF20243D.toInt())
            )
        }, FrameLayout.LayoutParams(-1, -1))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(54), dp(30), dp(54), dp(104))
        }
        content.addView(TextView(this).apply {
            text = "Selamat datang"
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        content.addView(TextView(this).apply {
            text = "Semua hiburan Anda, dalam satu tempat"
            textSize = 15f
            setTextColor(0xFFB8C5D8.toInt())
            setPadding(0, dp(6), 0, dp(28))
        })
        content.addView(TextView(this).apply {
            text = "Aplikasi TV"
            textSize = 19f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        appGrid = GridLayout(this).apply {
            columnCount = 6
            setPadding(0, dp(16), 0, 0)
            clipToPadding = false
        }
        content.addView(appGrid, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(content, FrameLayout.LayoutParams(-1, -1))

        val taskbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(16), dp(8))
            background = rounded(0xE6222938.toInt(), 20)
        }
        val startButton = taskbarButton("⊞", "Buka Start Menu") { showStartPanel() }
        taskbar.addView(startButton, LinearLayout.LayoutParams(dp(52), dp(46)))
        taskbar.addView(TextView(this).apply {
            text = "iOWindows"
            textSize = 14f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -1, 1f))
        val quickButton = taskbarButton("⚙", "Pengaturan cepat") { showQuickPanel() }
        taskbar.addView(quickButton, LinearLayout.LayoutParams(dp(48), dp(46)))
        clock = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(12), 0, 0, 0)
        }
        taskbar.addView(clock, LinearLayout.LayoutParams(-2, -1))
        root.addView(taskbar, FrameLayout.LayoutParams(-1, dp(64), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            leftMargin = dp(180)
            rightMargin = dp(180)
            bottomMargin = dp(14)
        })

        buildStartPanel()
        buildQuickPanel()
        setContentView(root)
        root.requestFocus()
    }

    private fun buildStartPanel() {
        startPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(20))
            background = rounded(0xF21D2636.toInt(), 24)
            visibility = View.GONE
            elevation = dp(18).toFloat()
        }
        startPanel.addView(TextView(this).apply {
            text = "Start"
            textSize = 23f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        search = EditText(this).apply {
            hint = "Cari aplikasi"
            textSize = 16f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF9BAAC0.toInt())
            background = rounded(0xFF303B50.toInt(), 14)
            setPadding(dp(14), 0, dp(14), 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    renderPanelApps(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE) {
                    val match = apps.firstOrNull { it.label.contains(text.toString(), true) }
                    if (match != null) launch(match.packageName)
                    true
                } else false
            }
        }
        startPanel.addView(search, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(14) })
        startPanel.addView(TextView(this).apply {
            text = "Disematkan dan semua aplikasi"
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(16), 0, dp(8))
        })
        val scroll = ScrollView(this)
        panelGrid = GridLayout(this).apply { columnCount = 4 }
        scroll.addView(panelGrid)
        startPanel.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(startPanel, FrameLayout.LayoutParams(dp(600), dp(500), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(88)
        })
    }

    private fun buildQuickPanel() {
        quickPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(20), dp(22), dp(20))
            background = rounded(0xF21D2636.toInt(), 22)
            visibility = View.GONE
            isFocusableInTouchMode = true
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            elevation = dp(18).toFloat()
        }
        quickPanel.addView(TextView(this).apply {
            text = "Pengaturan cepat"
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        addSettingRow("Jaringan", Settings.ACTION_WIFI_SETTINGS)
        addSettingRow("Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS)
        addSettingRow("Tampilan", Settings.ACTION_DISPLAY_SETTINGS)
        addSettingRow("Suara", Settings.ACTION_SOUND_SETTINGS)
        quickPanel.addView(TextView(this).apply {
            text = "Pilih untuk membuka pengaturan sistem Android."
            textSize = 11f
            setTextColor(0xFFB8C5D8.toInt())
            setPadding(0, dp(14), 0, 0)
        })
        root.addView(quickPanel, FrameLayout.LayoutParams(dp(360), -2, Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = dp(90)
            bottomMargin = dp(88)
        })
    }

    private fun addSettingRow(label: String, action: String) {
        val row = TextView(this).apply {
            text = label
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(0xFF303B50.toInt(), 12)
            setPadding(dp(16), 0, dp(16), 0)
            isFocusable = true
            isClickable = true
            setOnClickListener {
                try {
                    startActivity(Intent(action))
                    closePanels()
                } catch (_: Exception) {
                    try {
                        startActivity(Intent(Settings.ACTION_SETTINGS))
                        closePanels()
                    } catch (_: Exception) {
                        Toast.makeText(this@MainActivity, "Pengaturan tidak tersedia", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            setOnFocusChangeListener { view, focused ->
                view.background = rounded(if (focused) 0xFF405875.toInt() else 0xFF303B50.toInt(), 12)
            }
        }
        quickPanel.addView(row, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(9) })
    }

    @Suppress("DEPRECATION")
    private fun loadApps() {
        val pm = packageManager
        val tvIntent = Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.LEANBACK_LAUNCHER")
        val tvApps = pm.queryIntentActivities(tvIntent, PackageManager.MATCH_ALL)
        val results = if (tvApps.isNotEmpty()) tvApps else pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.MATCH_ALL
        )
        apps.clear()
        results.distinctBy { it.activityInfo.packageName }.forEach { resolved ->
            val info = resolved.activityInfo
            if (info.packageName != packageName) {
                apps.add(InstalledApp(info.loadLabel(pm).toString(), info.packageName, info.loadIcon(pm)))
            }
        }
        apps.sortBy { it.label.lowercase(Locale.getDefault()) }
        renderHomeApps()
        renderPanelApps(search.text?.toString().orEmpty())
    }

    private fun renderHomeApps() {
        appGrid.removeAllViews()
        apps.take(12).forEach { app -> appGrid.addView(appTile(app, 148)) }
        if (apps.isEmpty()) {
            appGrid.addView(TextView(this).apply {
                text = "Aplikasi TV belum ditemukan"
                textSize = 16f
                setTextColor(Color.WHITE)
            })
        }
    }

    private fun renderPanelApps(filter: String) {
        if (!::panelGrid.isInitialized) return
        panelGrid.removeAllViews()
        apps.filter { it.label.contains(filter, true) }.forEach { app ->
            panelGrid.addView(appTile(app, 126))
        }
    }

    private fun appTile(app: InstalledApp, width: Int): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            background = rounded(0x332E4058, 17)
            setPadding(dp(8), dp(10), dp(8), dp(10))
            setOnClickListener { launch(app.packageName) }
            setOnFocusChangeListener { view, focused ->
                view.background = rounded(if (focused) 0xFF405875.toInt() else 0x332E4058, 17)
                view.scaleX = if (focused) 1.05f else 1f
                view.scaleY = if (focused) 1.05f else 1f
            }
        }
        tile.addView(ImageView(this).apply {
            setImageDrawable(app.icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        tile.addView(TextView(this).apply {
            text = app.label
            textSize = 12f
            maxLines = 2
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, dp(7), 0, 0)
        }, LinearLayout.LayoutParams(-1, -2))
        tile.layoutParams = ViewGroup.LayoutParams(dp(width), dp(112))
        return tile
    }

    private fun taskbarButton(symbol: String, description: String, action: () -> Unit) =
        TextView(this).apply {
            text = symbol
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(0xFF60CDFF.toInt())
            background = rounded(0xFF303B50.toInt(), 14)
            contentDescription = description
            isFocusable = true
            setOnClickListener { action() }
            setOnFocusChangeListener { view, focused ->
                view.background = rounded(if (focused) 0xFF405875.toInt() else 0xFF303B50.toInt(), 14)
            }
        }

    private fun showStartPanel() {
        panelOpen = true
        quickOpen = false
        quickPanel.visibility = View.GONE
        startPanel.visibility = View.VISIBLE
        search.setText("")
        search.requestFocus()
    }

    private fun showQuickPanel() {
        quickOpen = true
        panelOpen = false
        startPanel.visibility = View.GONE
        quickPanel.visibility = View.VISIBLE
        quickPanel.getChildAt(1)?.requestFocus()
    }

    private fun closePanels() {
        panelOpen = false
        quickOpen = false
        startPanel.visibility = View.GONE
        quickPanel.visibility = View.GONE
        root.requestFocus()
    }

    private fun launch(packageName: String) {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) startActivity(intent)
        else Toast.makeText(this, "Aplikasi tidak dapat dibuka", Toast.LENGTH_SHORT).show()
        closePanels()
    }

    @Deprecated("Dipertahankan untuk kompatibilitas Android 6")
    override fun onBackPressed() {
        if (panelOpen || quickOpen) closePanels() else root.requestFocus()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (panelOpen) closePanels() else showStartPanel()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_SETTINGS) {
            showQuickPanel()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
