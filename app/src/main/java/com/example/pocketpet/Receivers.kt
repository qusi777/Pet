package com.example.pocketpet

import android.content.*
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val msg = i.getStringExtra("msg") ?: "Reminder"
        val id = i.getIntExtra("id", 2)
        val rep = i.getIntExtra("repeat", 0)
        Util.notify(c, id, msg)
        if (rep > 0) Util.schedule(c, msg, rep, rep, id) else Util.forget(c, id)
        PetService.instance?.alert("⏰ $msg")
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (Util.prefs(c).getBoolean("boot", false) && Settings.canDrawOverlays(c))
            c.startForegroundService(Intent(c, PetService::class.java))
    }
}

class PetNotifListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName || sbn.isOngoing) return
        val label = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString() }
        catch (e: Exception) { sbn.packageName.substringAfterLast('.') }
        PetService.instance?.onNotif(label)
    }
}
