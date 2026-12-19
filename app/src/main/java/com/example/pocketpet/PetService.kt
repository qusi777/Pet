package com.example.pocketpet

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class PetService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var root: LinearLayout
    private lateinit var pet: PetView
    private lateinit var bubble: TextView
    private lateinit var menu: LinearLayout
    private lateinit var lp: WindowManager.LayoutParams
    private val h = Handler(Looper.getMainLooper())

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("pet", "Pet", NotificationManager.IMPORTANCE_MIN))
        startForeground(1, Notification.Builder(this, "pet")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("PocketPet is awake").build())

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        pet = PetView(this)
        bubble = TextView(this).apply { visibility = View.GONE; setTextColor(Color.BLACK); setPadding(24, 12, 24, 12); background = rounded(Color.WHITE) }
        menu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(16, 16, 16, 16); background = rounded(Color.WHITE) }
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(menu); addView(bubble); addView(pet) }

        lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = 100; y = 600 }
        wm.addView(root, lp)
        pet.setOnTouchListener(touch())
        tick.run()
    }

    private fun rounded(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = 32f; setStroke(2, Color.LTGRAY) }

    private fun touch() = object : View.OnTouchListener {
        var dx = 0f; var dy = 0f; var sx = 0f; var sy = 0f; var dragging = false; var long = false
        val longPress = Runnable { long = true; toggleMenu() }
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY; dx = lp.x - e.rawX; dy = lp.y - e.rawY
                    dragging = false; long = false; h.postDelayed(longPress, 600)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && (abs(e.rawX - sx) > 15 || abs(e.rawY - sy) > 15)) {
                        dragging = true; h.removeCallbacks(longPress); pet.mood = Mood.SURPRISED
                    }
                    if (dragging) { lp.x = (e.rawX + dx).toInt(); lp.y = (e.rawY + dy).toInt(); wm.updateViewLayout(root, lp) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    h.removeCallbacks(longPress)
                    if (dragging) pet.mood = Mood.HAPPY else if (!long) { pet.poke(); say(randomLine()) }
                }
            }
            return true
        }
    }

    private fun randomLine() = listOf("Hi!", "Pet me more!", "Wanna check battery? Hold me.", "Snack?", "I live on your screen now.").random()

    private fun say(t: String) {
        bubble.text = t; bubble.visibility = View.VISIBLE
        h.removeCallbacks(hideBubble); h.postDelayed(hideBubble, 3000)
    }
    private val hideBubble = Runnable { bubble.visibility = View.GONE }

    // ---- helper features ----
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
    private fun storage(): String {
        val s = StatFs(Environment.getDataDirectory().path)
        return "%.1f GB free".format(s.availableBytes / 1e9)
    }
    private fun statusText(): String {
        val (b, chg) = battery()
        return "Battery $b%${if (chg) " (charging)" else ""}\nNet: ${net()}\nStorage: ${storage()}\n" +
            "${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    }

    private fun toggleMenu() {
        if (menu.visibility == View.VISIBLE) { menu.visibility = View.GONE; return }
        menu.removeAllViews()
        menu.addView(TextView(this).apply { text = statusText(); setTextColor(Color.BLACK); setPadding(8, 8, 8, 16) })
        fun item(label: String, f: () -> Unit) = menu.addView(TextView(this).apply {
            text = label; setTextColor(Color.rgb(0, 100, 200)); setPadding(8, 14, 8, 14); setOnClickListener { f(); menu.visibility = View.GONE }
        })
        fun open(action: String) = item(action.substringAfterLast('.').removeSuffix("_SETTINGS").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }) {
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        open(Settings.ACTION_WIFI_SETTINGS)
        open(Settings.ACTION_BLUETOOTH_SETTINGS)
        open(Settings.ACTION_BATTERY_SAVER_SETTINGS)
        open(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        item("Send pet to sleep") { stopSelf() }
        menu.visibility = View.VISIBLE
    }

    // pet mood follows phone state
    private val tick = object : Runnable {
        override fun run() {
            val (b, chg) = battery()
            if (pet.mood == Mood.HAPPY || pet.mood == Mood.SAD || pet.mood == Mood.SLEEPY) {
                val m = when { chg -> Mood.HAPPY; b < 15 -> Mood.SAD; b < 30 -> Mood.SLEEPY; else -> Mood.HAPPY }
                if (m == Mood.SAD && pet.mood != Mood.SAD) say("Battery $b%... feed me charger!")
                pet.mood = m
            }
            h.postDelayed(this, 5000)
        }
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        if (::root.isInitialized) wm.removeView(root)
        super.onDestroy()
    }
}
