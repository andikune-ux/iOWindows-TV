package dev.andikune.iowindowstv

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private lateinit var startPanel: LinearLayout
    private lateinit var appGrid: GridLayout
    private lateinit var panelGrid: GridLayout
    private lateinit var search: EditText
    private var panelOpen = false
    private val apps = mutableListOf<InstalledApp>()

    private data class InstalledApp(
        val label: String,
        val packageName: String,
        val icon: android.graphics.drawable.Drawable
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
        buildHome()
        loadApps()
    }

    private fun buildHome() {
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(16, 19, 29))
            isFocusableInTouchMode = true
        }
        val wallpaper = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(27, 65, 102), Color.rgb(16, 19, 29), Color.rgb(27, 34, 59))
            )
        }
        root.addView(wallpaper, FrameLayout.LayoutParams(-1, -1))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(54), dp(28), dp(54), dp(92))
        }
        content.addView(TextView(this).apply {
            text = "Selamat datang"
            textSize = 28f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        content.addView(TextView(this).apply {
            text = "Aplikasi TV Anda, dalam satu tempat"
            textSize = 14f
            setTextColor(0xFFB8C5D8.toInt())
            setPadding(0, dp(6), 0, dp(22))
        })
        content.addView(TextView(this).apply {
            text = "Aplikasi"
            textSize = 18f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        appGrid = GridLayout(this).apply {
            columnCount = 6
            setPadding(0, dp(14), 0, 0)
        }
        content.addView(appGrid, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(content, FrameLayout.LayoutParams(-1, -1))

        val taskbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
            background = rounded(0xE6222938.toInt(), 22)
        }
        val startButton = Button(this).apply {
            text = "⊞"
            textSize = 25f
            setTextColor(0xFF60CDFF.toInt())
            background = rounded(0xFF303B50.toInt(), 14)
            contentDescription = "Buka Start Menu"
            isFocusable = true
            setOnClickListener { toggleStartPanel() }
        }
        taskbar.addView(startButton, LinearLayout.LayoutParams(dp(54), dp(46)))
        taskbar.addView(TextView(this).apply {
            text = "  iOWindows TV"
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(dp(12), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        taskbar.addView(TextView(this).apply {
            text = SimpleDateFormat("HH:mm  •  dd MMM", Locale.getDefault()).format(Date())
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-2, -1))
        root.addView(taskbar, FrameLayout.LayoutParams(-1, dp(62), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            leftMargin = dp(190)
            rightMargin = dp(190)
            bottomMargin = dp(14)
        })

        startPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(20))
            background = rounded(0xF21D2636.toInt(), 24)
            visibility = View.GONE
            elevation = dp(18).toFloat()
        }
        startPanel.addView(TextView(this).apply {
            text = "Start"
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        search = EditText(this).apply {
            hint = "Cari aplikasi"
            textSize = 16f
            singleLine = true
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF9BAAC0.toInt())
            background = rounded(0xFF303B50.toInt(), 14)
            setPadding(dp(14), 0, dp(14), 0)
            setOnEditorActionListener { _, _, _ ->
                val query = text.toString().trim()
                apps.firstOrNull { it.label.contains(query, true) }?.let { launch(it.packageName) }
                true
            }
        }
        startPanel.addView(search, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(14) })
        startPanel.addView(TextView(this).apply {
            text = "Disematkan"
            textSize = 16f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(18), 0, dp(8))
        })
        val scroll = android.widget.ScrollView(this)
        panelGrid = GridLayout(this).apply { columnCount = 4 }
        scroll.addView(panelGrid)
        startPanel.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(startPanel, FrameLayout.LayoutParams(dp(560), dp(490), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(86)
        })
        setContentView(root)
        root.requestFocus()
    }

    @Suppress("DEPRECATION")
    private fun loadApps() {
        val pm = packageManager
        val leanbackIntent = Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.LEANBACK_LAUNCHER")
        val tvApps = pm.queryIntentActivities(leanbackIntent, PackageManager.MATCH_ALL)
        val candidates = if (tvApps.isNotEmpty()) tvApps else pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.MATCH_ALL
        )
        apps.clear()
        candidates.distinctBy { it.activityInfo.packageName }.forEach { resolved ->
            val info = resolved.activityInfo
            if (info.packageName != packageName) {
                apps.add(InstalledApp(info.loadLabel(pm).toString(), info.packageName, info.loadIcon(pm)))
            }
        }
        apps.sortBy { it.label.lowercase(Locale.getDefault()) }
        renderApps()
    }

    private fun renderApps() {
        appGrid.removeAllViews()
        panelGrid.removeAllViews()
        apps.take(12).forEach { app -> appGrid.addView(appTile(app, 150)) }
        apps.forEach { app -> panelGrid.addView(appTile(app, 112)) }
        if (apps.isEmpty()) {
            appGrid.addView(TextView(this).apply {
                text = "Belum ada aplikasi yang tersedia"
                setTextColor(Color.WHITE)
                textSize = 16f
            })
        }
    }

    private fun appTile(app: InstalledApp, width: Int): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            background = rounded(0x332E4058, 18)
            setPadding(dp(8), dp(10), dp(8), dp(10))
            setOnClickListener { launch(app.packageName) }
            setOnFocusChangeListener { view, focused ->
                view.background = rounded(if (focused) 0xFF405875.toInt() else 0x332E4058, 18)
                view.scaleX = if (focused) 1.04f else 1f
                view.scaleY = if (focused) 1.04f else 1f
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

    private fun toggleStartPanel() {
        panelOpen = !panelOpen
        startPanel.visibility = if (panelOpen) View.VISIBLE else View.GONE
        if (panelOpen) search.requestFocus() else root.requestFocus()
    }

    private fun launch(packageName: String) {
        packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it) }
        panelOpen = false
        startPanel.visibility = View.GONE
    }

    @Deprecated("Deprecated by Android; retained for API 23 compatibility")
    override fun onBackPressed() {
        if (panelOpen) {
            panelOpen = false
            startPanel.visibility = View.GONE
            root.requestFocus()
        } else {
            super.onBackPressed()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            toggleStartPanel()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
}
