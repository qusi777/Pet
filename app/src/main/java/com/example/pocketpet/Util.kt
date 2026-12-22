package com.example.pocketpet

import android.app.*
import android.content.*
import android.os.SystemClock

object Util {
    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("pet", Context.MODE_PRIVATE)
    private fun geminiPrefs(c: Context): SharedPreferences =
        c.getSharedPreferences("gemini_credentials", Context.MODE_PRIVATE)

    fun geminiKey(c: Context): String {
        val secure = geminiPrefs(c)
        val stored = secure.getString("key", null)
        if (stored != null) {
            prefs(c).edit().remove("gemini_key").remove("apikey").apply()
            return stored
        }

        val legacy = prefs(c).getString("gemini_key", "") ?: ""
        if (legacy.isNotEmpty()) secure.edit().putString("key", legacy).apply()
        prefs(c).edit().remove("gemini_key").remove("apikey").apply()
        return legacy
    }

    fun saveGeminiKey(c: Context, key: String) {
        geminiPrefs(c).edit().putString("key", key).apply()
        prefs(c).edit().remove("gemini_key").remove("apikey").apply()
    }

    fun notes(c: Context): MutableList<String> =
        (prefs(c).getString("notes", "") ?: "").split("\n").filter { it.isNotBlank() }.toMutableList()
    fun saveNotes(c: Context, l: List<String>) { prefs(c).edit().putString("notes", l.joinToString("\n")).apply() }
    fun pinned(c: Context): List<String> =
        (prefs(c).getString("pinned", "") ?: "").split(",").filter { it.isNotBlank() }
    fun setPinned(c: Context, l: List<String>) { prefs(c).edit().putString("pinned", l.joinToString(",")).apply() }

    fun notify(c: Context, id: Int, title: String) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("remind", "Reminders", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(id, Notification.Builder(c, "remind").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setAutoCancel(true).build())
    }

    // alarm survives pet service being killed
    fun schedule(c: Context, msg: String, minutes: Int, repeat: Int = 0, idIn: Int = -1, delayMs: Long = -1L) {
        val am = c.getSystemService(AlarmManager::class.java)
        val id = if (idIn >= 0) idIn else (System.currentTimeMillis() % 100000).toInt() + 10
        val pi = PendingIntent.getBroadcast(c, id,
            Intent(c, ReminderReceiver::class.java).putExtra("msg", msg).putExtra("id", id).putExtra("repeat", repeat),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + (if (delayMs >= 0) delayMs else minutes * 60_000L), pi)
        val ids = rids(c).toMutableSet(); ids.add(id.toString())
        prefs(c).edit().putStringSet("rids", ids).apply()
    }

    fun rids(c: Context): Set<String> = prefs(c).getStringSet("rids", emptySet()) ?: emptySet()

    fun forget(c: Context, id: Int) {
        val ids = rids(c).toMutableSet(); ids.remove(id.toString())
        prefs(c).edit().putStringSet("rids", ids).apply()
    }

    fun cancelAll(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        rids(c).forEach { s ->
            s.toIntOrNull()?.let { id ->
                am.cancel(PendingIntent.getBroadcast(c, id, Intent(c, ReminderReceiver::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
        }
        prefs(c).edit().remove("rids").apply()
    }
}
