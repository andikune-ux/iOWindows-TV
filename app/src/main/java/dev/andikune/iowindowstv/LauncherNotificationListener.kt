package dev.andikune.iowindowstv

import android.app.Notification
import android.content.ComponentName
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject

class LauncherNotificationListener : NotificationListenerService() {
    companion object {
        @Volatile private var connectedService: LauncherNotificationListener? = null

        fun openNotification(key: String): Boolean {
            if (key.isBlank()) return false
            val service = connectedService ?: return false
            val notification = service.activeNotifications?.firstOrNull { it.key == key }?.notification ?: return false
            return try {
                notification.contentIntent?.send()
                notification.contentIntent != null
            } catch (_: Exception) {
                false
            }
        }

        fun clearAllNotifications(): Boolean {
            val service = connectedService ?: return false
            return try {
                service.cancelAllNotifications()
                service.getSharedPreferences("launcher_notifications", android.content.Context.MODE_PRIVATE)
                    .edit().putString("items", "[]").apply()
                true
            } catch (_: Exception) {
                false
            }
        }

    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connectedService = this

        // Reconcile persisted entries with the current active set after reconnecting.
        getSharedPreferences("launcher_notifications", MODE_PRIVATE)
            .edit().putString("items", "[]").apply()
        activeNotifications?.forEach { storeNotification(it) }
    }

    override fun onListenerDisconnected() {
        if (connectedService === this) connectedService = null
        super.onListenerDisconnected()

        // Ask Android to reconnect the listener after a temporary system disconnection.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                requestRebind(ComponentName(this, LauncherNotificationListener::class.java))
            } catch (_: Exception) {
                // The system may reject rebinding while the package is being disabled.
            }
        }
    }

    override fun onDestroy() {
        if (connectedService === this) connectedService = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn?.let { storeNotification(it) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        val prefs = getSharedPreferences("launcher_notifications", MODE_PRIVATE)
        val old = readItems(prefs.getString("items", "[]"))
        val next = JSONArray()
        for (index in 0 until old.length()) {
            val item = old.optJSONObject(index)
            if (item == null || item.optString("key") != key) next.put(old.get(index))
        }
        prefs.edit().putString("items", next.toString()).apply()
    }

    private fun storeNotification(sbn: StatusBarNotification) {
        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        if (title.isBlank() && body.isBlank()) return
        val appName = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (_: Exception) { sbn.packageName }
        val display = listOf(appName, title, body).filter { it.isNotBlank() }.joinToString("\n")
        val prefs = getSharedPreferences("launcher_notifications", MODE_PRIVATE)
        val old = readItems(prefs.getString("items", "[]"))
        val next = JSONArray().put(JSONObject().put("key", sbn.key).put("package", sbn.packageName).put("display", display))
        for (index in 0 until old.length()) {
            val item = old.optJSONObject(index)
            val oldKey = item?.optString("key").orEmpty()
            if (oldKey != sbn.key && next.length() < 20) next.put(old.get(index))
            else if (item == null && next.length() < 20) next.put(old.get(index))
        }
        prefs.edit().putString("items", next.toString()).apply()
    }

    private fun readItems(raw: String?): JSONArray = try {
        JSONArray(raw ?: "[]")
    } catch (_: Exception) {
        JSONArray()
    }
}
