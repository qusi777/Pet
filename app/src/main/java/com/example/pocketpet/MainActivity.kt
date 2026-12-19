package com.example.pocketpet

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val prefs = Util.prefs(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        col.addView(TextView(this).apply {
            text = "PocketPet\nTap = pet it. Drag = carry. Hold = menu (feed, notes, reminders, focus, apps, tools)."
            textSize = 16f
        })
        val name = EditText(this).apply { hint = "Pet name"; setText(prefs.getString("name", "Pocket")) }
        col.addView(name)
        fun btn(t: String, f: () -> Unit) = col.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        btn("1. Allow draw over apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        btn("2. Wake pet") {
            prefs.edit().putString("name", name.text.toString().ifBlank { "Pocket" }).apply()
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            if (Settings.canDrawOverlays(this)) {
                stopService(Intent(this, PetService::class.java))
                startForegroundService(Intent(this, PetService::class.java))
            }
        }
        btn("Optional: notification access (pet peeks at alerts)") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        col.addView(CheckBox(this).apply {
            text = "Start pet when phone boots"
            isChecked = prefs.getBoolean("boot", false)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("boot", on).apply() }
        })
        btn("Sleep pet (hide)") { stopService(Intent(this, PetService::class.java)) }
        setContentView(col)
    }
}
