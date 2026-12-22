package com.example.pocketpet

import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.random.Random

object Jarvis {
    var torchOn = false
    var launched = false
    private var tts: TextToSpeech? = null
    private var ready = false
    private var inited = false
    private var pendingSpeech: String? = null
    private val main = Handler(Looper.getMainLooper())
    private val history = ArrayList<Pair<String, String>>()

    private const val SYS = "You are Jarvis, a witty, concise voice assistant on the user's Android phone. " +
        "Answer in at most two short spoken sentences, plain text only, no markdown, no emoji. " +
        "If the user wants the phone to DO something, reply with ONLY: ACTION: <command>, where command is one of: " +
        "flashlight on; flashlight off; volume up; volume down; mute; pause music; next song; set timer for N minutes; " +
        "remind me to X in N minutes; remind me to X at H:MM pm; set alarm for H:MM am; add note X; read my notes; " +
        "open <app name>; search for X; play X on youtube; navigate to X; call <digits>; go home; go back; recent apps; " +
        "take a screenshot; lock screen; open notifications; battery status; phone status; daily briefing. " +
        "Otherwise just answer."

    private val DUR = Regex("\\b(\\d+|forty five|forty|an?|one|two|three|four|five|six|seven|eight|nine|ten|fifteen|twenty|thirty|sixty)\\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?)\\b")
    private val AT = Regex("(?:at|for)\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?")
    private val NOTE1 = Regex("^(?:add|make|take|create|write)(?: a| an)?(?: new)? (?:note|todo|to-do|to do)(?: that| to| saying| about)? (.+)$")
    private val NOTE2 = Regex("^(?:note|remember)(?: that| to)? (.+)$")
    private val NOTE3 = Regex("^add (.+) to (?:my )?(?:notes?|todo list|to do list|todos?|shopping list)$")
    private val OPEN = Regex("^(?:open|launch|start|run|go to)(?: the)?(?: app)? (.+?)(?: app)?$")
    private val CONV = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:degrees? )?([a-z]+)\\s+(?:to|in|into)\\s+(?:degrees? )?([a-z]+)")

    private val jokes = listOf(
        "Why do programmers prefer dark mode? Because light attracts bugs.",
        "I would tell you a UDP joke, but you might not get it.",
        "There are 10 kinds of people: those who understand binary, and those who don't.",
        "A SQL query walks into a bar, sees two tables and asks: can I join you?",
        "Why did the phone wear glasses? It lost its contacts.",
        "I told my phone I needed space. Now it says storage is full.")

    private val settingsMap = listOf(
        "wifi" to Settings.ACTION_WIFI_SETTINGS, "wi-fi" to Settings.ACTION_WIFI_SETTINGS,
        "bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS, "battery saver" to Settings.ACTION_BATTERY_SAVER_SETTINGS,
        "battery" to Settings.ACTION_BATTERY_SAVER_SETTINGS, "storage" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
        "display" to Settings.ACTION_DISPLAY_SETTINGS, "brightness" to Settings.ACTION_DISPLAY_SETTINGS,
        "dark mode" to Settings.ACTION_DISPLAY_SETTINGS, "dark theme" to Settings.ACTION_DISPLAY_SETTINGS,
        "sound" to Settings.ACTION_SOUND_SETTINGS, "developer" to Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
        "accessibility" to Settings.ACTION_ACCESSIBILITY_SETTINGS, "date" to Settings.ACTION_DATE_SETTINGS,
        "location" to Settings.ACTION_LOCATION_SOURCE_SETTINGS, "airplane" to Settings.ACTION_AIRPLANE_MODE_SETTINGS,
        "language" to Settings.ACTION_LOCALE_SETTINGS, "privacy" to Settings.ACTION_PRIVACY_SETTINGS,
        "security" to Settings.ACTION_SECURITY_SETTINGS, "mobile data" to Settings.ACTION_DATA_ROAMING_SETTINGS,
        "apps" to Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS)

    fun user(c: Context): String = Util.prefs(c).getString("user", "boss") ?: "boss"

    // ---------------- setup / voice ----------------
    fun init(c: Context) {
        if (inited) return
        inited = true
        val app = c.applicationContext
        try {
            app.getSystemService(CameraManager::class.java).registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { torchOn = enabled }
            }, null)
        } catch (e: Exception) {}
        tts = TextToSpeech(app) { st ->
            if (st == TextToSpeech.SUCCESS) {
                val language = tts?.setLanguage(Locale.getDefault())
                if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.UK)
                }
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { jState(3) }
                    override fun onDone(utteranceId: String?) { jState(0) }
                    override fun onError(utteranceId: String?) { jState(0) }
                })
                ready = true
                pendingSpeech?.let {
                    pendingSpeech = null
                    speak(app, it)
                }
            } else {
                inited = false
            }
        }
    }

    private fun jState(n: Int) { main.post { PetService.instance?.setJState(n) } }

    fun speak(c: Context, text: String) {
        if (!Util.prefs(c).getBoolean("voice", true)) return
        if (!ready) {
            pendingSpeech = text
            return
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis")
    }

    fun stopSpeaking() {
        pendingSpeech = null
        tts?.stop()
    }

    // ---------------- entry point ----------------
    fun handle(c: Context, raw: String, depth: Int = 0, cb: (String) -> Unit) {
        val ctx = c.applicationContext
        init(ctx)
        var t = raw.lowercase(Locale.getDefault()).trim()
        t = t.replace(Regex("\\b([ap])\\.?\\s?m\\b\\.?"), "$1m")
        t = t.replace(Regex("^(hey |hi |ok |okay )?jarvis[,.!]? ?"), "")
        t = t.replace(Regex("^((please|can you|could you|would you|will you) )+"), "")
        t = t.replace(Regex("[?!]+$"), "").replace(Regex(" please$"), "").trim().trim(',', '.')
        val r = try { local(ctx, t) } catch (e: Exception) { "Something went wrong: ${e.message}" }
        if (r != null) { cb(r); return }
        if (depth > 0) { cb("I understood, ${user(ctx)}, but I can't do that yet."); return }
        ask(ctx, raw) { reply ->
            if (reply.startsWith("ACTION:")) handle(c, reply.removePrefix("ACTION:").trim(), 1, cb) else cb(reply)
        }
    }

    // ---------------- local skills ----------------
    private fun local(c: Context, t: String): String? {
        val u = user(c)
        val pet = PetService.instance
        fun has(vararg ws: String) = ws.any { t.contains(it) }
        fun w(vararg ws: String) = ws.any { Regex("\\b" + Regex.escape(it) + "\\b").containsMatchIn(t) }
        fun launch(i: Intent) { launched = true; c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        fun gact(action: Int, ok: String): String {
            val s = JarvisAccessibility.instance
            if (s == null) { launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); return "I need accessibility access first, $u. Opening the settings." }
            s.performGlobalAction(action); return ok
        }

        if (t.isEmpty()) return "Yes, $u?"
        if (t in listOf("hello", "hi", "hey", "yo", "are you there", "you there", "wake up")) return "At your service, $u."
        if (has("how are you")) return "Fully operational, $u."
        if (has("thank")) return "Always a pleasure, $u."
        if (t.startsWith("help") || has("what can you do", "who are you", "your name"))
            return "I'm Jarvis. I set timers, alarms and reminders, take notes, open apps, search, navigate, control flashlight, volume and music, " +
                "press home, back, lock or screenshot, do maths and conversions, and report phone status. With an API key I can answer anything."

        if (has("briefing", "brief me", "daily summary", "good morning", "good evening", "good afternoon")) return briefing(c)
        if (has("phone status", "system status", "status report", "diagnostic", "how is my phone", "how's my phone")) return status(c)

        // pet
        if (has("feed the pet", "feed pet", "feed yourself")) { pet?.feed(); return "Fed. Nom nom." }
        if (has("go to sleep", "sleep mode")) { pet?.setSleep(true); return "Sleeping. Goodnight, $u." }
        if (t.startsWith("focus") || has("start focus", "focus mode")) {
            val n = Regex("(\\d+)").find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 25
            if (pet != null) pet.startFocus(n) else Util.schedule(c, "Focus session done!", n)
            return "Focus mode for $n minutes. I'll stay quiet."
        }

        // timers / alarms / reminders
        if (has("cancel") && has("reminder", "timer", "alarm")) { Util.cancelAll(c); return "All my reminders are cancelled." }
        if (w("timer")) {
            val d = findDur(t) ?: return "For how long, $u?"
            Util.schedule(c, "Timer done!", 0, 0, -1, d.first)
            return "Timer set for ${fmt(d.first)}."
        }
        if (has("set an alarm", "set alarm", "wake me")) {
            val m = AT.find(t) ?: return "What time, $u?"
            var hr = m.groupValues[1].toInt(); val mi = m.groupValues[2].ifEmpty { "0" }.toInt(); val ap = m.groupValues[3]
            if (ap == "pm" && hr < 12) hr += 12
            if (ap == "am" && hr == 12) hr = 0
            launch(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hr).putExtra(AlarmClock.EXTRA_MINUTES, mi).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            return "Alarm set for %d:%02d.".format(hr, mi)
        }
        if (t.startsWith("remind me")) {
            val rest = t.removePrefix("remind me").trim()
            val d = findDur(rest)
            val at = if (d == null) AT.find(rest) else null
            val delay: Long? = d?.first ?: at?.let { untilMs(it.groupValues[1].toInt(), it.groupValues[2].ifEmpty { "0" }.toInt(), it.groupValues[3]) }
            val range: IntRange? = d?.second ?: at?.range
            if (delay == null || range == null) return "When should I remind you, $u?"
            var what = rest.removeRange(range).trim()
            repeat(2) { what = what.replace(Regex("^(in|at|to|that|about)\\s+"), "").replace(Regex("\\s+(in|at|for)$"), "").trim() }
            if (what.isEmpty()) what = "your reminder"
            Util.schedule(c, what, 0, 0, -1, delay)
            return "Okay $u, I'll remind you to $what in ${fmt(delay)}."
        }

        // notes
        val n1 = NOTE1.find(t) ?: NOTE3.find(t) ?: NOTE2.find(t)
        if (n1 != null) { val l = Util.notes(c); l.add(n1.groupValues[1]); Util.saveNotes(c, l); return "Noted: ${n1.groupValues[1]}." }
        if (has("clear my notes", "clear notes", "delete all notes")) { Util.saveNotes(c, emptyList()); return "Notes cleared." }
        if (has("my notes", "my todos", "todo list", "to do list", "read notes", "list notes")) {
            val l = Util.notes(c)
            return if (l.isEmpty()) "You have no notes, $u." else "You have ${l.size} notes: " + l.take(5).joinToString(". ")
        }

        // device control
        if (w("flashlight", "torch") || has("lights on", "light on", "light off")) {
            val off = Regex("\\boff\\b|disable").containsMatchIn(t)
            val on = Regex("\\bon\\b|enable").containsMatchIn(t)
            val target = if (off) false else if (on) true else !torchOn
            return try {
                val cm = c.getSystemService(CameraManager::class.java)
                cm.setTorchMode(cm.cameraIdList[0], target); torchOn = target
                if (target) "Flashlight on." else "Flashlight off."
            } catch (e: Exception) { "I can't reach the flashlight." }
        }
        val am = c.getSystemService(AudioManager::class.java)
        Regex("volume (?:to|at) (\\d+)").find(t)?.let {
            val p = it.groupValues[1].toInt().coerceIn(0, 100)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * p / 100, AudioManager.FLAG_SHOW_UI)
            return "Volume at $p percent."
        }
        if (has("volume up", "louder", "turn it up", "raise the volume", "increase volume", "turn up")) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); return "Volume up."
        }
        if (has("volume down", "quieter", "turn it down", "lower the volume", "decrease volume", "turn down")) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI); return "Volume down."
        }
        if (w("unmute")) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI); return "Unmuted." }
        if (w("mute")) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI); return "Muted." }
        fun media(code: Int) { am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
        if (Regex("^(play|resume)( the)?( music| song| track| playback)?$").matches(t)) { media(KeyEvent.KEYCODE_MEDIA_PLAY); return "Playing." }
        if (w("pause") || has("stop the music", "stop music")) { media(KeyEvent.KEYCODE_MEDIA_PAUSE); return "Paused." }
        if (has("next song", "next track", "skip this", "skip song")) { media(KeyEvent.KEYCODE_MEDIA_NEXT); return "Next track." }
        if (has("previous song", "previous track", "last song")) { media(KeyEvent.KEYCODE_MEDIA_PREVIOUS); return "Previous track." }

        // accessibility actions
        if (has("go home", "home screen")) return gact(AccessibilityService.GLOBAL_ACTION_HOME, "Home.")
        if (has("go back") && !has("song", "track")) return gact(AccessibilityService.GLOBAL_ACTION_BACK, "Back.")
        if (has("recent apps", "recents", "app switcher")) return gact(AccessibilityService.GLOBAL_ACTION_RECENTS, "Recent apps.")
        if (has("notification panel", "notification shade", "open notifications", "pull down notifications")) return gact(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Notifications.")
        if (has("quick settings")) return gact(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, "Quick settings.")
        if (has("power menu")) return gact(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG, "Power menu.")
        if (has("lock the screen", "lock screen", "lock the phone", "lock phone", "lock my phone")) {
            return if (Build.VERSION.SDK_INT >= 28) gact(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, "Locking.") else "Not supported on this Android version."
        }
        if (w("screenshot")) {
            return if (Build.VERSION.SDK_INT >= 28) gact(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, "Screenshot taken.") else "Not supported on this Android version."
        }

        // settings
        val verbs = has("setting", "open", "turn", "switch", "toggle", "enable", "disable")
        val key = settingsMap.firstOrNull { t.contains(it.first) }
        if (key != null && verbs) {
            launch(Intent(key.second))
            return if (has("turn", "switch", "toggle", "enable", "disable"))
                "Android doesn't let apps flip that directly, $u. Opening ${key.first} settings." else "Opening ${key.first} settings."
        }

        // info
        if (w("time") && has("what", "current", "tell")) return "It's ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())}, $u."
        if (w("date", "today") || has("what day", "day is it")) return "Today is ${SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date())}."
        if (w("battery") && !has("saver")) { val (b, chg) = battery(c); return "Battery is at $b percent${if (chg) " and charging" else ""}." }
        if (has("storage", "disk space", "free space")) return "Storage: ${storage()}."
        if (w("ram") || has("memory usage", "free memory")) return "Memory: ${ram(c)}."
        if (has("ip address", "my ip")) return "Your local IP is ${ip()}."
        if (has("am i online", "am i connected", "internet connection", "what network")) return "You're on ${net(c)}."
        if (has("device info", "about my phone", "what phone", "which phone", "android version", "kernel")) return deviceShort()
        if (has("token usage", "tokens")) return tokenLine(c)

        // open things
        OPEN.find(t)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q == "sleep") return null
            if (Regex("^[a-z0-9-]+\\.[a-z]{2,}(/.*)?$").matches(q)) { launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://$q"))); return "Opening $q." }
            val app = findApp(c, q) ?: return "I can't find an app called $q."
            c.packageManager.getLaunchIntentForPackage(app.first)?.let { launch(it); return "Opening ${app.second}." }
            return "I can't open ${app.second}."
        }
        Regex("^(?:play|watch|search youtube for) (.+?)(?: on youtube)?$").find(t)?.takeIf { has("youtube") }?.let {
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(it.groupValues[1]))))
            return "Searching YouTube for ${it.groupValues[1]}."
        }
        Regex("^(?:navigate|directions|take me|route|drive)(?: to)? (.+)$").find(t)?.let {
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(it.groupValues[1])))); return "Navigating to ${it.groupValues[1]}."
        }
        Regex("^(?:where is|find|show me) (.+?)(?: near me| nearby)?$").find(t)?.takeIf { has("near me", "nearby", "where is") }?.let {
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(it.groupValues[1])))); return "Looking for ${it.groupValues[1]}."
        }
        Regex("^(?:call|dial|phone) ([0-9 +-]+)$").find(t)?.let {
            launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + it.groupValues[1].replace(" ", "")))); return "Dialing."
        }
        if (t.startsWith("call ")) return "I can't read contacts, $u. Say the number."
        if (has("weather", "forecast")) { webSearch(c, "weather"); return "Here's the weather." }
        Regex("^(?:search(?: the web)?(?: for)?|google|look up) (.+)$").find(t)?.let { webSearch(c, it.groupValues[1]); return "Searching for ${it.groupValues[1]}." }

        // maths and conversions
        CONV.find(t)?.let { m ->
            val a = unit(m.groupValues[2]); val b = unit(m.groupValues[3])
            if (a != null && b != null) convert(m.groupValues[1].toDouble(), a, b)?.let { r -> return "${num(m.groupValues[1].toDouble())} ${name(a)} is ${num(r)} ${name(b)}." }
        }
        Regex("square root of (\\d+(?:\\.\\d+)?)").find(t)?.let { return "It's ${num(sqrt(it.groupValues[1].toDouble()))}." }
        var e = t.replace(Regex("^(what is|what's|calculate|compute|how much is) "), "")
            .replace(Regex("(\\d+(?:\\.\\d+)?)\\s*(?:percent|%)\\s*of\\s*(\\d+(?:\\.\\d+)?)"), "($1/100*$2)")
            .replace(" multiplied by ", "*").replace(" times ", "*").replace(" divided by ", "/").replace(" over ", "/")
            .replace(" plus ", "+").replace(" minus ", "-").replace("×", "*").replace("÷", "/")
            .replace(Regex("(?<=\\d)\\s*x\\s*(?=\\d)"), "*").replace(",", "")
        e = e.replace(" ", "")
        if (Regex("^[0-9+\\-*/().]+$").matches(e) && Regex("[0-9]").containsMatchIn(e) && Regex("[+\\-*/]").containsMatchIn(e)) {
            calc(e)?.let { return "That's ${num(it)}." }
        }

        // fun
        if (w("joke")) return jokes.random()
        if (has("flip a coin", "coin flip", "heads or tails")) return if (Random.nextBoolean()) "Heads." else "Tails."
        if (has("roll a die", "roll a dice", "roll the dice", "roll dice")) return "You rolled a ${Random.nextInt(1, 7)}."
        Regex("random number between (\\d+) and (\\d+)").find(t)?.let {
            val a = it.groupValues[1].toInt(); val b = it.groupValues[2].toInt()
            return if (b > a) "${Random.nextInt(a, b + 1)}." else "Give me a bigger second number."
        }
        return null
    }

    // ---------------- helpers ----------------
    private fun findDur(s: String): Pair<Long, IntRange>? {
        if (s.contains("half an hour") || s.contains("half hour")) {
            val i = s.indexOf("half"); return 30 * 60_000L to (i..(i + 3))
        }
        val m = DUR.find(s) ?: return null
        val n = numWord(m.groupValues[1]) ?: 1L
        val u = m.groupValues[2]
        val mul = if (u.startsWith("sec")) 1000L else if (u.startsWith("min")) 60_000L else 3_600_000L
        return n * mul to m.range
    }

    private fun numWord(s: String): Long? = s.toLongOrNull() ?: mapOf("a" to 1L, "an" to 1L, "one" to 1L, "two" to 2L, "three" to 3L, "four" to 4L,
        "five" to 5L, "six" to 6L, "seven" to 7L, "eight" to 8L, "nine" to 9L, "ten" to 10L, "fifteen" to 15L, "twenty" to 20L,
        "thirty" to 30L, "forty" to 40L, "forty five" to 45L, "sixty" to 60L)[s]

    private fun untilMs(h: Int, m: Int, ap: String): Long {
        var hr = h
        if (ap == "pm" && hr < 12) hr += 12
        if (ap == "am" && hr == 12) hr = 0
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, hr.coerceIn(0, 23)); cal.set(Calendar.MINUTE, m.coerceIn(0, 59)); cal.set(Calendar.SECOND, 0)
        if (cal.timeInMillis <= now) {
            if (ap.isEmpty() && hr < 12 && cal.timeInMillis + 12 * 3_600_000L > now) cal.add(Calendar.HOUR_OF_DAY, 12) else cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis - now
    }

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        return when {
            s >= 3600 && s % 3600 == 0L -> "${s / 3600} hour" + (if (s / 3600 > 1) "s" else "")
            s >= 60 -> "${(s + 30) / 60} minute" + (if ((s + 30) / 60 > 1) "s" else "")
            else -> "$s seconds"
        }
    }

    private fun num(v: Double): String =
        if (v == floor(v) && abs(v) < 1e12) v.toLong().toString() else "%.3f".format(v).trimEnd('0').trimEnd('.')

    private class P(val s: String) {
        var i = 0
        fun peek(): Char = if (i < s.length) s[i] else '\u0000'
        fun expr(): Double { var v = term(); while (true) { when (peek()) { '+' -> { i++; v += term() }; '-' -> { i++; v -= term() }; else -> return v } } }
        fun term(): Double { var v = factor(); while (true) { when (peek()) { '*' -> { i++; v *= factor() }; '/' -> { i++; v /= factor() }; else -> return v } } }
        fun factor(): Double {
            if (peek() == '-') { i++; return -factor() }
            if (peek() == '(') { i++; val v = expr(); if (peek() == ')') i++ else throw IllegalStateException(); return v }
            val st = i
            while (peek().isDigit() || peek() == '.') i++
            if (st == i) throw IllegalStateException()
            return s.substring(st, i).toDouble()
        }
    }

    private fun calc(s: String): Double? = try { val p = P(s); val v = p.expr(); if (p.i == s.length && !v.isNaN() && !v.isInfinite()) v else null } catch (e: Exception) { null }

    private fun unit(s: String): String? = when (s) {
        "km", "kilometer", "kilometers", "kilometre", "kilometres" -> "km"
        "mile", "miles", "mi" -> "mi"
        "kg", "kilogram", "kilograms", "kilo", "kilos" -> "kg"
        "pound", "pounds", "lb", "lbs" -> "lb"
        "celsius" -> "c"
        "fahrenheit" -> "f"
        "meter", "meters", "metre", "metres" -> "m"
        "foot", "feet", "ft" -> "ft"
        "cm", "centimeter", "centimeters", "centimetre", "centimetres" -> "cm"
        "inch", "inches" -> "in"
        else -> null
    }

    private fun name(u: String) = when (u) { "km" -> "kilometres"; "mi" -> "miles"; "kg" -> "kilograms"; "lb" -> "pounds"; "c" -> "degrees Celsius"
        "f" -> "degrees Fahrenheit"; "m" -> "metres"; "ft" -> "feet"; "cm" -> "centimetres"; else -> "inches" }

    private fun convert(v: Double, a: String, b: String): Double? = when (a + ">" + b) {
        "km>mi" -> v * 0.621371; "mi>km" -> v / 0.621371
        "kg>lb" -> v * 2.20462; "lb>kg" -> v / 2.20462
        "c>f" -> v * 9 / 5 + 32; "f>c" -> (v - 32) * 5 / 9
        "m>ft" -> v * 3.28084; "ft>m" -> v / 3.28084
        "cm>in" -> v / 2.54; "in>cm" -> v * 2.54
        else -> null
    }

    private fun findApp(c: Context, q: String): Pair<String, String>? {
        val pm = c.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }
        val ql = q.lowercase().trim()
        return apps.firstOrNull { it.second.lowercase() == ql }
            ?: apps.firstOrNull { it.second.lowercase().startsWith(ql) }
            ?: apps.firstOrNull { it.second.lowercase().contains(ql) }
            ?: apps.firstOrNull { it.second.length > 2 && ql.contains(it.second.lowercase()) }
    }

    private fun webSearch(c: Context, q: String) {
        launched = true
        c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // ---------------- phone info ----------------
    private fun battery(c: Context): Pair<Int, Boolean> {
        val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return (lvl * 100 / scale) to (st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL)
    }

    private fun storage(): String { val s = StatFs(Environment.getDataDirectory().path); return "%.1f gigabytes free".format(s.availableBytes / 1e9) }

    private fun ram(c: Context): String {
        val mi = ActivityManager.MemoryInfo(); c.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
        return "%.1f of %.1f gigabytes free".format(mi.availMem / 1e9, mi.totalMem / 1e9)
    }

    private fun net(c: Context): String {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        val k = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "no network"
        return when {
            k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            k.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
            else -> "a network"
        }
    }

    private fun ip(): String = try {
        java.net.NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .firstOrNull { !it.isLoopbackAddress && it is java.net.Inet4Address }?.hostAddress ?: "unknown"
    } catch (e: Exception) { "unknown" }

    private fun deviceShort() = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT}, " +
        "security patch ${Build.VERSION.SECURITY_PATCH}, kernel ${System.getProperty("os.version")}."

    private fun status(c: Context): String {
        val (b, chg) = battery(c)
        return "Battery $b percent${if (chg) ", charging" else ""}. On ${net(c)}. Storage ${storage()}. Memory ${ram(c)}."
    }

    private fun briefing(c: Context): String {
        val u = user(c)
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greet = if (hr < 12) "Good morning" else if (hr < 18) "Good afternoon" else "Good evening"
        val (b, chg) = battery(c)
        val notes = Util.notes(c)
        val noteLine = if (notes.isEmpty()) "You have no open notes." else "You have ${notes.size} open notes. First: ${notes[0]}."
        return "$greet, $u. It's ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())} on ${SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date())}. " +
            "Battery is at $b percent${if (chg) " and charging" else ""}. $noteLine ${Util.rids(c).size} reminders pending."
    }

    // ---------------- Gemini AI ----------------
    fun tokenLine(c: Context): String {
        val p = Util.prefs(c)
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        if (p.getString("gemini_tok_day", "") != today) return "Gemini tokens today: 0 in / 0 out"
        return "Gemini tokens today: ${p.getLong("gemini_tok_in", 0)} in / ${p.getLong("gemini_tok_out", 0)} out"
    }

    private fun addTokens(c: Context, i: Long, o: Long) {
        val p = Util.prefs(c)
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val reset = p.getString("gemini_tok_day", "") != today
        p.edit().putString("gemini_tok_day", today)
            .putLong("gemini_tok_in", (if (reset) 0L else p.getLong("gemini_tok_in", 0)) + i)
            .putLong("gemini_tok_out", (if (reset) 0L else p.getLong("gemini_tok_out", 0)) + o).apply()
    }

    private fun ask(c: Context, q: String, done: (String) -> Unit) {
        val p = Util.prefs(c)
        val key = Util.geminiKey(c).trim()
        if (key.isEmpty()) {
            if (Regex("^(what|who|when|where|how|why|is|are|does|do|can)\\b").containsMatchIn(q.lowercase())) { webSearch(c, q); done("Searching the web for that.") }
            else done("Sorry ${user(c)}, I didn't get that. Add a Gemini API key in the app to enable AI answers.")
            return
        }
        val model = (p.getString("gemini_model", "") ?: "").ifBlank { "gemini-2.5-flash" }
        if (!Regex("^[A-Za-z0-9._-]+$").matches(model)) {
            done("The Gemini model name is invalid.")
            return
        }
        Thread {
            var out = ""
            val reply = try {
                val contents = JSONArray()
                history.forEach { (role, text) ->
                    contents.put(JSONObject()
                        .put("role", if (role == "assistant") "model" else "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", text))))
                }
                contents.put(JSONObject().put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", q))))
                val body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYS))))
                    .put("contents", contents)
                    .put("generationConfig", JSONObject().put("maxOutputTokens", 300))
                val con = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                    .openConnection() as HttpURLConnection
                val (code, txt) = try {
                    con.requestMethod = "POST"
                    con.connectTimeout = 15000
                    con.readTimeout = 30000
                    con.doOutput = true
                    con.setRequestProperty("x-goog-api-key", key)
                    con.setRequestProperty("content-type", "application/json")
                    con.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    val responseCode = con.responseCode
                    val responseText = (if (responseCode in 200..299) con.inputStream else con.errorStream)
                        ?.bufferedReader()?.use { it.readText() }.orEmpty()
                    responseCode to responseText
                } finally {
                    con.disconnect()
                }
                when {
                    code == 401 || code == 403 -> "Gemini rejected the API key or access."
                    code == 429 -> "Gemini's quota is temporarily unavailable. Try again later."
                    code !in 200..299 -> "Gemini returned error $code."
                    else -> {
                        val j = JSONObject(txt)
                        j.optJSONObject("usageMetadata")?.let {
                            addTokens(c, it.optLong("promptTokenCount"), it.optLong("candidatesTokenCount"))
                        }
                        val parts = j.optJSONArray("candidates")?.optJSONObject(0)
                            ?.optJSONObject("content")?.optJSONArray("parts")
                        if (parts != null) {
                            for (k in 0 until parts.length()) {
                                val text = parts.optJSONObject(k)?.optString("text").orEmpty()
                                if (text.isNotBlank()) out += text
                            }
                        }
                        out = out.trim()
                        if (out.isEmpty()) "Gemini returned no text response." else {
                            history.add("user" to q)
                            history.add("assistant" to out)
                            while (history.size > 8) { history.removeAt(0); history.removeAt(0) }
                            out
                        }
                    }
                }
            } catch (e: Exception) { "I can't reach my brain: ${e.message}" }
            main.post { done(reply) }
        }.start()
    }
}
