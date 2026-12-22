package com.example.pocketpet

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val prefs = Util.prefs(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        col.addView(TextView(this).apply {
            text = "PocketPet + Jarvis\nTap orb = talk. Double-tap = action. Hold = menu. Also: Quick Settings tile “Jarvis”."
            textSize = 16f
        })
        fun field(hint: String, value: String?, pw: Boolean = false) = EditText(this).apply {
            this.hint = hint; setText(value); setSingleLine()
            if (pw) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }.also { col.addView(it) }
        val user = field("What should Jarvis call you?", prefs.getString("user", "boss"))
        val name = field("Pet name", prefs.getString("name", "Pocket"))
        val key = field("Claude API key (optional, lets Jarvis answer anything)", prefs.getString("apikey", ""), true)
        val model = field("Model (default claude-haiku-5-5)", prefs.getString("model", ""))
        fun check(t: String, k: String, def: Boolean) = col.addView(CheckBox(this).apply {
            text = t; isChecked = prefs.getBoolean(k, def)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(k, on).apply() }
        })
        check("Jarvis orb skin (off = pet)", "jarvis", true)
        check("Jarvis speaks replies", "voice", true)
        check("Start when phone boots", "boot", false)
        fun saveAll() = prefs.edit().putString("user", user.text.toString().ifBlank { "boss" })
            .putString("name", name.text.toString().ifBlank { "Pocket" })
            .putString("apikey", key.text.toString().trim()).putString("model", model.text.toString().trim()).apply()
        fun btn(t: String, f: () -> Unit) = col.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        btn("1. Allow draw over apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        btn("2. Allow microphone") { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) }
        btn("3. Wake Jarvis") {
            saveAll()
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
            if (Settings.canDrawOverlays(this)) {
                stopService(Intent(this, PetService::class.java))
                startForegroundService(Intent(this, PetService::class.java))
            }
        }
        btn("Optional: accessibility (home/back/lock/screenshot)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        btn("Optional: notification access (peek at alerts)") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        btn("Save settings") { saveAll(); Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show() }
        btn("Sleep (hide)") { stopService(Intent(this, PetService::class.java)) }
        col.addView(TextView(this).apply { text = "\n" + Jarvis.tokenLine(this@MainActivity); textSize = 14f })
        setContentView(ScrollView(this).apply { addView(col) })
    }
}
