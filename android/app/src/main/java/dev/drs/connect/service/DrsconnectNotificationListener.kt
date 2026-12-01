package dev.drs.connect.service

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.drs.connect.net.DrsconnectHub
import dev.drs.connect.protocol.Outbound
import dev.drs.connect.store.Prefs
import dev.drs.connect.store.TokenStore

class DrsconnectNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        // Garantiza que haya socket abierto si el usuario ya emparejó.
        if (Prefs(this).enabled && TokenStore(this).load() != null && DrsconnectHub.client == null) DrsconnectService.start(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!shouldForward(sbn)) return
        val ex = sbn.notification.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) { sbn.packageName }
        DrsconnectHub.send(Outbound.NotificationPosted(sbn.key, label, sbn.packageName, title, text, sbn.postTime))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (!shouldForward(sbn, checkContent = false)) return
        DrsconnectHub.send(Outbound.NotificationRemoved(sbn.key))
    }

    private fun shouldForward(sbn: StatusBarNotification, checkContent: Boolean = true): Boolean {
        if (sbn.packageName == packageName) return false
        if (sbn.packageName in Prefs(this).muted) return false
        if (checkContent) {
            val f = sbn.notification.flags
            if (f and Notification.FLAG_ONGOING_EVENT != 0) return false
            if (f and Notification.FLAG_FOREGROUND_SERVICE != 0) return false
            if (f and Notification.FLAG_GROUP_SUMMARY != 0) return false
        }
        return true
    }
}
