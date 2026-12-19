package dev.andikune.iowindowstv

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject

class LauncherNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val body = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && body.isBlank()) return
        val appName = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (_: Exception) { sbn.packageName }
        val display = listOf(appName, title, body).filter { it.isNotBlank() }.joinToString("\n")
        val prefs = getSharedPreferences("launcher_notifications", MODE_PRIVATE)
        val old = try { JSONArray(prefs.getString("items", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val next = JSONArray().put(display)
        for (index in 0 until minOf(old.length(), 19)) {
            val value = old.optString(index)
            if (value != display) next.put(value)
        }
        prefs.edit().putString("items", next.toString()).apply()
    }
}
