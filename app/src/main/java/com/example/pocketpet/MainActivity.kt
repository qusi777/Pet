package com.example.pocketpet

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.app.role.RoleManager
import android.provider.Settings
import android.text.InputType
import android.widget.*

class MainActivity : Activity() {
    private lateinit var assistantStatus: TextView
    private var persistSettings: (() -> Unit)? = null
    private var waitingForOverlay = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        waitingForOverlay = b?.getBoolean("waiting_for_overlay") ?: false
        val prefs = Util.prefs(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(28), dp(24), dp(24))
        }
        col.addView(TextView(this).apply {
            text = "PocketPet + Jarvis\nYour floating companion and system assistant. Use Wispr Flow from the keyboard to dictate."
            textSize = 18f
        })
        col.addView(TextView(this).apply {
            text = "Built-in actions run on your phone. Unmatched requests go to Gemini only after you add a key."
            textSize = 14f
            setPadding(0, dp(8), 0, dp(8))
        })
        assistantStatus = TextView(this).apply { textSize = 14f; setPadding(0, 16, 0, 16) }
        col.addView(assistantStatus)
        fun section(title: String) {
            col.addView(TextView(this).apply {
                text = title
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, dp(18), 0, dp(4))
            })
        }
        fun field(hint: String, value: String?, pw: Boolean = false) = EditText(this).apply {
            this.hint = hint; setText(value); setSingleLine()
            textSize = 16f
            if (pw) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }.also { col.addView(it) }
        section("Personalize")
        val user = field("What should Jarvis call you?", prefs.getString("user", "boss"))
        val name = field("Pet name", prefs.getString("name", "Pocket"))
        section("AI answers (optional)")
        val key = field("Gemini API key (optional; create one in Google AI Studio)", Util.geminiKey(this), true)
        val model = field("Gemini model (default: gemini-2.5-flash)", prefs.getString("gemini_model", ""))
        fun check(t: String, k: String, def: Boolean) = col.addView(CheckBox(this).apply {
            text = t; isChecked = prefs.getBoolean(k, def)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(k, on).apply() }
        })
        check("Jarvis orb skin (off = pet)", "jarvis", true)
        check("Jarvis speaks replies", "voice", true)
        check("Start when phone boots", "boot", false)
        section("System integration")
        val saveAll: () -> Unit = {
            prefs.edit().putString("user", user.text.toString().ifBlank { "boss" })
            .putString("name", name.text.toString().ifBlank { "Pocket" })
            .putString("gemini_model", model.text.toString().trim()).apply()
            Util.saveGeminiKey(this, key.text.toString().trim())
        }
        persistSettings = saveAll
        fun btn(t: String, f: () -> Unit) = col.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        btn("1. Allow draw over apps") {
            if (Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Overlay access is already enabled.", Toast.LENGTH_SHORT).show()
            } else {
                saveAll()
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        }
        btn("2. Set up Wispr Flow keyboard") {
            saveAll()
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        btn("Set Jarvis as device assistant") { saveAll(); requestAssistantRole() }
        btn("3. Wake Jarvis") { wakeJarvis(saveAll) }
        btn("Optional: accessibility (home/back/lock/screenshot)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        btn("Optional: notification access (peek at alerts)") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        btn("Save settings") { saveAll(); Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show() }
        btn("Sleep (hide)") {
            stopService(Intent(this, PetService::class.java))
            assistantStatus.text = assistantStatusText().replace("Companion: awake", "Companion: stopping")
            assistantStatus.postDelayed({ assistantStatus.text = assistantStatusText() }, 500)
        }
        col.addView(TextView(this).apply {
            text = "\n" + Jarvis.tokenLine(this@MainActivity)
            textSize = 14f
        })
        setContentView(ScrollView(this).apply { addView(col) })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("waiting_for_overlay", waitingForOverlay)
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        persistSettings?.invoke()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::assistantStatus.isInitialized) {
            assistantStatus.text = assistantStatusText()
            if (waitingForOverlay && Settings.canDrawOverlays(this)) {
                waitingForOverlay = false
                requestNotificationPermissionOrStart()
            }
        }
    }

    private fun assistantStatusText(): String {
        val assistant = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            "Assistant role: choose Jarvis in device settings."
        } else {
            val roles = getSystemService(RoleManager::class.java)
            when {
                !roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT) -> "Assistant role: unavailable on this device."
                roles.isRoleHeld(RoleManager.ROLE_ASSISTANT) -> "Assistant: Jarvis is the device default."
                else -> "Assistant: not set as the device default."
            }
        }
        val overlay = if (Settings.canDrawOverlays(this)) "Overlay: ready" else "Overlay: permission needed"
        val companion = if (PetService.instance != null) "Companion: awake" else "Companion: asleep"
        return "$assistant\n$overlay  ·  $companion"
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                if (!roles.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
                    startActivity(roles.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
                }
                return
            }
        }
        startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
    }

    private fun wakeJarvis(saveAll: () -> Unit) {
        saveAll()
        if (!Settings.canDrawOverlays(this)) {
            waitingForOverlay = true
            Toast.makeText(this, "Allow display over other apps, then return here.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        requestNotificationPermissionOrStart()
    }

    private fun requestNotificationPermissionOrStart() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        } else {
            startPetService()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2) {
            if (grantResults.firstOrNull() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Notifications are off; reminders may not be visible.", Toast.LENGTH_LONG).show()
            }
            startPetService()
        }
    }

    private fun startPetService() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Overlay permission is required for the floating companion.", Toast.LENGTH_LONG).show()
            assistantStatus.text = assistantStatusText()
            return
        }
        stopService(Intent(this, PetService::class.java))
        startForegroundService(Intent(this, PetService::class.java))
        Toast.makeText(this, "Jarvis is waking up.", Toast.LENGTH_SHORT).show()
        assistantStatus.text = assistantStatusText().replace("Companion: asleep", "Companion: starting")
        assistantStatus.postDelayed({ assistantStatus.text = assistantStatusText() }, 1000)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
}
