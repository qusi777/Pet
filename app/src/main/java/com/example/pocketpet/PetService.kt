package com.example.pocketpet

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.*
import android.provider.Settings
import android.view.*
import android.view.animation.AccelerateInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

class PetService : Service() {
    companion object { var instance: PetService? = null }

    private lateinit var wm: WindowManager
    private lateinit var root: LinearLayout
    private lateinit var pet: PetView
    private lateinit var bubble: TextView
    private lateinit var menu: LinearLayout
    private lateinit var menuBox: ScrollView
    private lateinit var lp: WindowManager.LayoutParams
    private lateinit var prefs: SharedPreferences
    private val h = Handler(Looper.getMainLooper())
    private val colors = intArrayOf(Color.rgb(255, 183, 77), Color.rgb(244, 143, 177), Color.rgb(129, 199, 255),
        Color.rgb(165, 214, 167), Color.rgb(206, 147, 216), Color.rgb(224, 224, 224))
    private val accNames = listOf("none", "bow", "party hat", "glasses", "crown")
    private val sizes = floatArrayOf(0.75f, 1f, 1.3f)
    private val alphas = floatArrayOf(1f, 0.7f, 0.4f)
    private val dblNames = listOf("open menu", "flashlight", "play/pause music", "first pinned app", "Jarvis voice")
    private val tips = listOf(
        "Weird lag? Restart phone once a week.",
        "Dark mode saves battery on OLED screens.",
        "Dev options: tap Build number 7 times.",
        "Animation scale 0.5x makes phone feel faster.",
        "Clear one app cache: App info → Storage.",
        "Settings → Battery shows what drains you.",
        "Lower screen timeout to save battery.",
        "Back up photos before big updates.",
        "Check app permissions in Privacy settings.",
        "Wi-Fi calling helps when signal is weak.")

    private var hunger = 80f
    private var joy = 80f
    private var energy = 90f
    private var xp = 0
    private var sleeping = false
    private var dragging = false
    private var torchOn: Boolean
        get() = Jarvis.torchOn
        set(v) { Jarvis.torchOn = v }
    private var lastCry = 0L
    private var lastPeek = 0L
    private var lastWater = 0L
    private var focusUntil = 0L
    private var warned80 = false
    private var warned20 = false
    private var lastTap = 0L
    private var wasQuiet = false
    private var quietAwake = false
    private var falling: ValueAnimator? = null
    private var dir = 1
    private var walkLeft = 0
    private var pauseLeft = 0

    private val dm get() = resources.displayMetrics
    private val level get() = xp / 40 + 1
    private val petName get() = prefs.getString("name", "Pocket") ?: "Pocket"
    private fun floor() = (56 * dm.density).toInt()
    private fun focusing() = focusUntil > SystemClock.elapsedRealtime()

    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int) = START_STICKY

    override fun onCreate() {
        super.onCreate()
        instance = this
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("pet", "Pet", NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "pet").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("PocketPet is awake").setContentText("Tap to open settings / wake pet").setContentIntent(open).build())

        prefs = Util.prefs(this)
        hunger = prefs.getFloat("hunger", 80f); joy = prefs.getFloat("joy", 80f)
        energy = prefs.getFloat("energy", 90f); xp = prefs.getInt("xp", 0)
        lastWater = SystemClock.elapsedRealtime()

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        pet = PetView(this)
        pet.tint = colors[prefs.getInt("color", 0).coerceIn(0, colors.size - 1)]
        pet.accessory = prefs.getInt("acc", 0).coerceIn(0, accNames.size - 1)
        pet.sizeF = sizes[prefs.getInt("size", 1).coerceIn(0, sizes.size - 1)]
        bubble = TextView(this).apply { visibility = View.GONE; setTextColor(Color.BLACK); setPadding(24, 12, 24, 12); background = rounded(Color.WHITE); maxWidth = (240 * dm.density).toInt() }
        menu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16, 16, 16, 16) }
        menuBox = ScrollView(this).apply { visibility = View.GONE; background = rounded(Color.WHITE); addView(menu) }
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(menuBox); addView(bubble); addView(pet) }

        lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.BOTTOM or Gravity.START; x = 60; y = (dm.heightPixels * 0.6f).toInt() }
        wm.addView(root, lp)
        pet.setOnTouchListener(touch())
        root.setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_OUTSIDE && menuBox.visibility == View.VISIBLE) closeMenu(); false }
        bubble.setOnClickListener { h.removeCallbacks(hideBubble); hideBubble.run() }
        root.alpha = alphas[prefs.getInt("alpha", 0).coerceIn(0, alphas.size - 1)]
        Jarvis.init(applicationContext); applyStyle()
        registerReceiver(power, IntentFilter(Intent.ACTION_POWER_CONNECTED))
        say(if (jv) "Jarvis online. Tap me and speak." else "Hi! I am $petName. Hold me for menu.")
        fall(); walk.run(); tick.run()
    }

    private fun rounded(color: Int, stroke: Int = Color.LTGRAY) = GradientDrawable().apply { setColor(color); cornerRadius = 32f; setStroke(2, stroke) }
    private fun upd() { if (root.isAttachedToWindow) wm.updateViewLayout(root, lp) }
    private fun save() = prefs.edit().putFloat("hunger", hunger).putFloat("joy", joy).putFloat("energy", energy).putInt("xp", xp).apply()

    private fun clamp() {
        root.measure(0, 0)
        lp.x = lp.x.coerceIn(0, maxOf(0, dm.widthPixels - root.measuredWidth))
        val top = maxOf(floor(), dm.heightPixels - root.measuredHeight - (60 * dm.density).toInt())
        lp.y = lp.y.coerceIn(floor(), top)
        upd()
    }

    // ---------- touch ----------
    private fun touch() = object : View.OnTouchListener {
        var dx = 0f; var dy = 0f; var sx = 0f; var sy = 0f; var long = false
        val longPress = Runnable { long = true; toggleMenu() }
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    falling?.cancel()
                    sx = e.rawX; sy = e.rawY; dx = lp.x - e.rawX; dy = lp.y + e.rawY
                    dragging = false; long = false; h.postDelayed(longPress, 600)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && (abs(e.rawX - sx) > 15 || abs(e.rawY - sy) > 15)) {
                        dragging = true; h.removeCallbacks(longPress); pet.mood = Mood.SURPRISED; pet.walking = false
                    }
                    if (dragging) {
                        lp.x = (e.rawX + dx).toInt()
                        lp.y = (dy - e.rawY).toInt().coerceAtLeast(floor())
                        clamp()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    h.removeCallbacks(longPress)
                    if (dragging) { dragging = false; pet.mood = if (sleeping) Mood.SLEEPY else Mood.HAPPY; joy = minOf(100f, joy + 1f); fall() }
                    else if (!long) tap()
                }
            }
            return true
        }
    }

    private fun fall() {
        falling?.cancel()
        if (jv || lp.y <= floor()) return
        falling = ValueAnimator.ofInt(lp.y, floor()).apply {
            duration = 450; interpolator = AccelerateInterpolator()
            addUpdateListener { lp.y = it.animatedValue as Int; upd() }
            addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(a: Animator) { pet.hop() } })
            start()
        }
    }

    private fun quietNow(): Boolean {
        if (!prefs.getBoolean("quiet", false)) return false
        val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        return hr >= 23 || hr < 7
    }

    private fun doubleTap() {
        when (prefs.getInt("dbl", 1)) {
            0 -> showMenu("main")
            1 -> torch()
            2 -> media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            4 -> openVoice()
            else -> {
                val p = Util.pinned(this).firstOrNull()
                val i = if (p != null) packageManager.getLaunchIntentForPackage(p) else null
                if (i != null) launch(i) else say("Pin an app first (menu → My apps)")
            }
        }
    }

    private fun tap() {
        val t = SystemClock.elapsedRealtime()
        if (t - lastTap < 350) { lastTap = 0; h.removeCallbacks(listenRun); doubleTap(); return }
        lastTap = t
        if (jv) { h.postDelayed(listenRun, 340); return }
        if (sleeping) { setSleep(false); return }
        pet.poke(); joy = minOf(100f, joy + 2f); addXp(1)
        say(when {
            focusing() -> "Shh... focus mode."
            hunger < 30f -> "Tummy rumble... Feed me?"
            joy < 30f -> "Play with me!"
            energy < 25f -> "Sleepy..."
            else -> listOf("Hi!", "Pet me more!", "Hold me for menu.", "Boop!", "Need a note or reminder?").random()
        })
    }

    fun say(t: String, ms: Long = 3500) {
        styleBubble()
        bubble.text = t; bubble.visibility = View.VISIBLE; clamp()
        h.removeCallbacks(hideBubble); h.postDelayed(hideBubble, ms)
    }
    private val hideBubble = Runnable { bubble.visibility = View.GONE; upd() }

    // called from receivers
    fun alert(msg: String) { say(msg, 10_000); pet.hop() }
    fun onNotif(label: String) {
        val now = SystemClock.elapsedRealtime()
        if (!prefs.getBoolean("peek", true) || focusing() || sleeping || quietNow() || now - lastPeek < 4000) return
        lastPeek = now
        h.post { say("🔔 $label"); pet.hop() }
    }

    // ---------- pet actions ----------
    private fun addXp(n: Int) { val old = level; xp += n; if (level > old) say("Level up! Lv $level ✨") }

    fun feed() {
        if (sleeping) setSleep(false)
        if (hunger > 95f) { say("I'm full!"); return }
        hunger = minOf(100f, hunger + 30f); joy = minOf(100f, joy + 3f); addXp(3)
        pet.mood = Mood.EAT; say("Nom nom!")
        h.postDelayed({ if (pet.mood == Mood.EAT) pet.mood = Mood.HAPPY }, 2500)
    }

    fun play() {
        if (sleeping) { say("Zzz... let me sleep"); return }
        if (energy < 15f) { say("Too tired..."); return }
        joy = minOf(100f, joy + 20f); energy = maxOf(0f, energy - 10f); hunger = maxOf(0f, hunger - 5f); addXp(4)
        pet.mood = Mood.LOVE; say("Wheee!")
        for (i in 0..2) h.postDelayed({ pet.hop() }, i * 500L)
        h.postDelayed({ if (pet.mood == Mood.LOVE) pet.mood = Mood.HAPPY }, 1800)
    }

    fun setSleep(s: Boolean, quiet: Boolean = false) {
        if (!s && !quiet && quietNow()) quietAwake = true
        sleeping = s; pet.walking = false; pet.mood = if (s) Mood.SLEEPY else Mood.HAPPY
        if (!quiet) say(if (s) "Zzz..." else "Yawn... hi!")
    }

    fun startFocus(min: Int) {
        focusUntil = SystemClock.elapsedRealtime() + min * 60_000L
        Util.schedule(this, "Focus session done! 🎉 Take a break.", min)
        pet.mood = Mood.WORK; say("Focus $min min. I stay quiet.")
    }

    private val power = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            hunger = minOf(100f, hunger + 20f); say("Charger! Power snack. Yum.")
            pet.mood = Mood.EAT; h.postDelayed({ if (pet.mood == Mood.EAT) pet.mood = Mood.HAPPY }, 2000)
        }
    }

    private val unhide = Runnable { root.visibility = View.VISIBLE; say("I'm back!") }
    fun hideFor(min: Int) { closeMenu(); root.visibility = View.INVISIBLE; h.postDelayed(unhide, min * 60_000L) }

    // ---------- helper tools ----------
    private fun battery(): Pair<Int, Boolean> {
        val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        return (lvl * 100 / scale) to chg
    }

    private fun net(): String {
        val cm = getSystemService(ConnectivityManager::class.java)
        val c = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "offline"
        return when {
            c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
            else -> "online"
        }
    }

    private fun ip(): String = try {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }?.hostAddress ?: "none"
    } catch (e: Exception) { "?" }

    private fun statusText(): String {
        val (b, chg) = battery()
        val s = StatFs(Environment.getDataDirectory().path)
        val mi = ActivityManager.MemoryInfo(); getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
        val up = SystemClock.elapsedRealtime() / 3600000.0
        return "Battery $b%${if (chg) " (charging)" else ""}\nNet: ${net()}  IP: ${ip()}\n" +
            "Storage: %.1f GB free\nRAM: %.1f / %.1f GB free\nUptime: %.1f h".format(s.availableBytes / 1e9, mi.availMem / 1e9, mi.totalMem / 1e9, up) + "\n" + Jarvis.tokenLine(this)
    }

    private fun deviceInfo(): String =
        "Model: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})\nAndroid ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}\n" +
        "Patch: ${Build.VERSION.SECURITY_PATCH}\nKernel: ${System.getProperty("os.version")}\nABI: ${Build.SUPPORTED_ABIS.joinToString()}\n" +
        "Build: ${Build.DISPLAY}\nScreen: ${dm.widthPixels}x${dm.heightPixels} @${dm.densityDpi}dpi\nIP: ${ip()}"

    private fun torch() {
        try {
            val cm = getSystemService(CameraManager::class.java)
            torchOn = !torchOn
            cm.setTorchMode(cm.cameraIdList[0], torchOn)
            say(if (torchOn) "Light on!" else "Light off.")
        } catch (e: Exception) { torchOn = false; say("No flashlight here.") }
    }

    private fun volume(up: Boolean) = getSystemService(AudioManager::class.java).adjustStreamVolume(
        AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)

    private fun media(code: Int) {
        val am = getSystemService(AudioManager::class.java)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun launch(i: Intent) = startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    // ---------- Jarvis ----------
    private val jv get() = prefs.getBoolean("jarvis", true)
    private val listenRun = Runnable { openVoice() }
    fun openVoice() = launch(Intent(this, VoiceActivity::class.java))
    fun setJState(s: Int) { if (::pet.isInitialized) pet.jState = s }
    private fun hud() = rounded(Color.argb(240, 8, 22, 38), Color.rgb(0, 229, 255))
    private fun cInfo() = if (jv) Color.rgb(200, 250, 255) else Color.BLACK
    private fun cItem() = if (jv) Color.rgb(0, 229, 255) else Color.rgb(0, 100, 200)
    private fun styleBubble() {
        bubble.setTextColor(if (jv) Color.rgb(200, 250, 255) else Color.BLACK)
        bubble.background = if (jv) hud() else rounded(Color.WHITE)
    }
    private fun applyStyle() { pet.jarvis = jv; styleBubble(); menuBox.background = if (jv) hud() else rounded(Color.WHITE) }

    // ---------- menu ----------
    private fun bar(v: Float): String { val n = (v / 20f).toInt().coerceIn(0, 5); return "█".repeat(n) + "░".repeat(5 - n) }

    private val menuIdle = Runnable { closeMenu() }
    private fun closeMenu() { h.removeCallbacks(menuIdle); menuBox.visibility = View.GONE; upd() }
    private fun toggleMenu() { if (menuBox.visibility == View.VISIBLE) closeMenu() else showMenu("main") }

    private fun showMenu(page: String) {
        menu.removeAllViews()
        menuBox.background = if (jv) hud() else rounded(Color.WHITE)
        val maxW = (240 * dm.density).toInt()
        fun info(t: String) = menu.addView(TextView(this).apply { this.text = t; setTextColor(cInfo()); textSize = 15f; setPadding(8, 8, 8, 12); maxWidth = maxW })
        fun item(label: String, keep: Boolean = false, f: () -> Unit) = menu.addView(TextView(this).apply {
            this.text = label; setTextColor(cItem()); textSize = 16f; setPadding(8, 14, 8, 14); maxWidth = maxW
            setOnClickListener { f(); if (!keep) closeMenu() }
        })
        fun open(label: String, action: String) = item(label) { launch(Intent(action)) }
        fun back() = item("← Back", true) { showMenu("main") }
        fun toggle(label: String, key: String, def: Boolean) =
            item("$label: ${if (prefs.getBoolean(key, def)) "ON" else "OFF"}", true) {
                prefs.edit().putBoolean(key, !prefs.getBoolean(key, def)).apply(); showMenu("opts")
            }

        when (page) {
            "notes" -> {
                item("➕ Add note / todo") { launch(Intent(this, InputActivity::class.java).putExtra("mode", "note")) }
                val notes = Util.notes(this)
                if (notes.isEmpty()) info("No notes yet.") else {
                    info("Tap a note = done ✔")
                    notes.take(8).forEachIndexed { i, n ->
                        item("☐ $n", true) {
                            val l = Util.notes(this); if (i < l.size) l.removeAt(i)
                            Util.saveNotes(this, l); addXp(2); showMenu("notes")
                        }
                    }
                }
                if (notes.isNotEmpty()) item("📋 Copy all notes") {
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("notes", notes.joinToString("\n") { "- $it" })); say("Notes copied!")
                }
                back()
            }
            "time" -> {
                item("🎯 Focus 25 min (pet stays quiet)") { startFocus(25) }
                item("☕ Break 5 min") { Util.schedule(this, "Break over! Back to work ☕", 5); say("Break 5 min. Relax!") }
                item("⏰ Remind me in 10 min") { Util.schedule(this, "10 minutes passed!", 10); say("OK, 10 min.") }
                item("⏲ Timer 1 min") { Util.schedule(this, "1 min timer done!", 1); say("Timer: 1 min") }
                item("⏲ Timer 3 min") { Util.schedule(this, "3 min timer done!", 3); say("Timer: 3 min") }
                item("⏲ Timer 5 min") { Util.schedule(this, "5 min timer done!", 5); say("Timer: 5 min") }
                item("⏰ Custom / repeating reminder…") { launch(Intent(this, InputActivity::class.java).putExtra("mode", "remind")) }
                item("🗑 Cancel all reminders (${Util.rids(this).size})") { Util.cancelAll(this); say("Reminders cancelled.") }
                back()
            }
            "apps" -> {
                val pk = Util.pinned(this)
                if (pk.isEmpty()) info("No apps pinned yet.")
                pk.forEach { p ->
                    val label = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(p, 0)).toString() } catch (e: Exception) { null }
                    if (label != null) item("▶ $label") { packageManager.getLaunchIntentForPackage(p)?.let { launch(it) } }
                }
                item("✏ Choose apps") { launch(Intent(this, AppsActivity::class.java)) }
                back()
            }
            "tools" -> {
                item(if (torchOn) "🔦 Flashlight OFF" else "🔦 Flashlight ON", true) { torch(); showMenu("tools") }
                item("🔊 Volume up", true) { volume(true) }
                item("🔉 Volume down", true) { volume(false) }
                item("⏮ Previous track", true) { media(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
                item("⏯ Play / pause", true) { media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
                item("⏭ Next track", true) { media(KeyEvent.KEYCODE_MEDIA_NEXT) }
                item("🪙 Flip coin", true) { say(if (Random.nextBoolean()) "🪙 Heads!" else "🪙 Tails!") }
                item("🎲 Roll dice", true) { say("🎲 ${Random.nextInt(1, 7)}") }
                item("💡 Android tip", true) { say(tips.random(), 8000) }
                item("📱 Device info", true) { showMenu("device") }
                back()
            }
            "device" -> {
                info(deviceInfo())
                item("📋 Copy to clipboard") {
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("device", deviceInfo())); say("Copied!")
                }
                item("← Back", true) { showMenu("tools") }
            }
            "status" -> { info(statusText()); back() }
            "settings" -> {
                listOf("Wi-Fi" to Settings.ACTION_WIFI_SETTINGS, "Bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
                    "Battery saver" to Settings.ACTION_BATTERY_SAVER_SETTINGS, "Storage" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
                    "Display" to Settings.ACTION_DISPLAY_SETTINGS, "Sound" to Settings.ACTION_SOUND_SETTINGS,
                    "Apps" to Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS, "Date & time" to Settings.ACTION_DATE_SETTINGS,
                    "Developer options" to Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "All settings" to Settings.ACTION_SETTINGS
                ).forEach { (l, a) -> open(l, a) }
                back()
            }
            "look" -> {
                item("🎨 Change color") {
                    val i = (prefs.getInt("color", 0) + 1) % colors.size
                    prefs.edit().putInt("color", i).apply(); pet.tint = colors[i]; say("New look!")
                }
                item("🎩 Accessory (${accNames[pet.accessory]})") {
                    val i = (pet.accessory + 1) % accNames.size
                    prefs.edit().putInt("acc", i).apply(); pet.accessory = i; say("Looking good: ${accNames[i]}")
                }
                item("📏 Change size") {
                    val i = (prefs.getInt("size", 1) + 1) % sizes.size
                    prefs.edit().putInt("size", i).apply(); pet.sizeF = sizes[i]; say("Size changed!")
                }
                item("👻 Opacity") {
                    val i = (prefs.getInt("alpha", 0) + 1) % alphas.size
                    prefs.edit().putInt("alpha", i).apply(); root.alpha = alphas[i]; say("Opacity ${(alphas[i] * 100).toInt()}%")
                }
                item("🙈 Hide for 30 min") { hideFor(30) }
                back()
            }
            "opts" -> {
                toggle("🔋 Battery guard (80% / 20% alerts)", "guard", true)
                toggle("💧 Water reminder (hourly)", "water", false)
                toggle("🔔 Peek at notifications", "peek", true)
                item("   ↳ Grant notification access") { launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                item("🤖 Skin: ${if (jv) "Jarvis orb" else "Pet"}", true) { prefs.edit().putBoolean("jarvis", !jv).apply(); applyStyle(); fall(); showMenu("opts") }
                toggle("🔊 Jarvis speaks replies", "voice", true)
                item("♿ Accessibility access (home/back/lock/screenshot)") { launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                toggle("🚶 Walk around (pet skin)", "walk", true)
                toggle("🌙 Quiet hours 23:00–07:00 (pet sleeps)", "quiet", false)
                item("👆 Double-tap: ${dblNames[prefs.getInt("dbl", 1).coerceIn(0, dblNames.size - 1)]}", true) {
                    prefs.edit().putInt("dbl", (prefs.getInt("dbl", 1) + 1) % dblNames.size).apply(); showMenu("opts")
                }
                toggle("🚀 Start on phone boot", "boot", false)
                back()
            }
            else -> {
                val left = ((focusUntil - SystemClock.elapsedRealtime()) / 60000).toInt() + 1
                val n = Util.notes(this).size
                val extra = (if (focusing()) "\n🎯 Focus: $left min left" else "") + (if (n > 0) "\n📝 $n open note(s)" else "")
                if (jv) info("Jarvis online · ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())}\nBattery ${battery().first}%" + extra)
                else info("$petName · Lv $level (xp $xp)\nFood   ${bar(hunger)}\nJoy     ${bar(joy)}\nEnergy ${bar(energy)}" + extra)
                item("🎤 Ask Jarvis") { openVoice() }
                item("📋 Daily briefing") { Jarvis.handle(this, "briefing") { r -> Jarvis.speak(this, r); say(r, 12000) } }
                if (!jv) {
                    item("🍖 Feed") { feed() }
                    item("🎾 Play") { play() }
                    item(if (sleeping) "☀ Wake up" else "😴 Sleep") { setSleep(!sleeping) }
                }
                item("📝 Notes & todos", true) { showMenu("notes") }
                item("⏰ Reminders & focus", true) { showMenu("time") }
                item("🚀 My apps", true) { showMenu("apps") }
                item("🧰 Tools", true) { showMenu("tools") }
                item("📊 Phone status", true) { showMenu("status") }
                item("⚙ Settings shortcuts", true) { showMenu("settings") }
                item("🎭 Pet look", true) { showMenu("look") }
                item("🛠 Pet options", true) { showMenu("opts") }
                item("Close pet") { stopSelf() }
            }
        }
        menuBox.visibility = View.VISIBLE
        menu.measure(0, 0)
        menuBox.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, minOf(menu.measuredHeight, (dm.heightPixels * 0.55f).toInt()))
        menuBox.scrollTo(0, 0)
        clamp()
        h.removeCallbacks(menuIdle); h.postDelayed(menuIdle, 25_000)
    }

    // ---------- loops ----------
    private val walk = object : Runnable {
        override fun run() {
            val onFloor = lp.y <= floor() + 2
            val busy = jv || !prefs.getBoolean("walk", true) || dragging || sleeping || focusing() || menuBox.visibility == View.VISIBLE || !onFloor || pet.mood == Mood.EAT || root.visibility != View.VISIBLE
            if (busy) pet.walking = false
            else if (pauseLeft > 0) { pauseLeft--; pet.walking = false }
            else if (walkLeft <= 0) {
                if (Random.nextInt(4) == 0) pauseLeft = Random.nextInt(20, 80)
                else { dir = if (Random.nextBoolean()) 1 else -1; walkLeft = Random.nextInt(30, 120) }
                pet.walking = false
            } else {
                walkLeft--; pet.walking = true; pet.facing = dir
                val maxX = maxOf(0, dm.widthPixels - root.width)
                lp.x += (dir * 3 * dm.density).toInt()
                if (lp.x < 0) { lp.x = 0; dir = 1 }
                if (lp.x > maxX) { lp.x = maxX; dir = -1 }
                upd()
            }
            h.postDelayed(this, 50)
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val (b, chg) = battery()
            val now = SystemClock.elapsedRealtime()
            val q = quietNow()
            if (q && !sleeping && !quietAwake) setSleep(true, true)
            if (!q && wasQuiet) { quietAwake = false; if (sleeping) setSleep(false, true) }
            wasQuiet = q
            if (sleeping) {
                energy = minOf(100f, energy + 1.2f); hunger = maxOf(0f, hunger - 0.03f)
                if (energy >= 100f && !q) setSleep(false)
            } else {
                hunger = maxOf(0f, hunger - 0.15f); joy = maxOf(0f, joy - 0.10f); energy = maxOf(0f, energy - 0.06f)
                if (energy < 10f && !jv) setSleep(true)
            }
            if (focusUntil != 0L && !focusing()) { focusUntil = 0; addXp(10); say("Focus done! +10 xp 🎉", 8000) }
            when (pet.mood) {
                Mood.HAPPY, Mood.SAD, Mood.SLEEPY, Mood.WORK -> pet.mood = when {
                    sleeping -> Mood.SLEEPY
                    focusing() -> Mood.WORK
                    hunger < 20f || joy < 20f || (b < 15 && !chg) -> Mood.SAD
                    else -> Mood.HAPPY
                }
                else -> {}
            }
            // battery guard
            if (prefs.getBoolean("guard", true)) {
                if (chg && b >= 80 && !warned80) { warned80 = true; Util.notify(this@PetService, 3, "Battery $b% — unplug to keep it healthy"); if (!q) alert("🔋 $b%! Unplug me, battery likes 80%.") }
                if (!chg) warned80 = false
                if (!chg && b <= 20 && !warned20) { warned20 = true; Util.notify(this@PetService, 4, "Battery low: $b%"); if (!q) alert("🪫 Battery $b%. Find a charger!") }
                if (chg || b > 25) warned20 = false
            }
            // water
            if (prefs.getBoolean("water", false) && now - lastWater > 3_600_000L) {
                lastWater = now; Util.notify(this@PetService, 5, "💧 Time to drink water"); if (!q) alert("💧 Drink some water!")
            }
            // needs
            if (!sleeping && !focusing() && !q && !jv && now - lastCry > 120_000) {
                val msg = when {
                    hunger < 20f -> "Hungry... hold me, tap Feed."
                    joy < 20f -> "Bored! Play with me?"
                    else -> null
                }
                if (msg != null) { say(msg); lastCry = now }
            }
            save()
            h.postDelayed(this, 5000)
        }
    }

    override fun onDestroy() {
        instance = null
        h.removeCallbacksAndMessages(null)
        falling?.cancel()
        try { unregisterReceiver(power) } catch (e: Exception) {}
        if (torchOn) try { val cm = getSystemService(CameraManager::class.java); cm.setTorchMode(cm.cameraIdList[0], false) } catch (e: Exception) {}
        if (::prefs.isInitialized) save()
        if (::root.isInitialized) wm.removeView(root)
        super.onDestroy()
    }
}
