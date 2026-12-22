package com.example.pocketpet

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*

class VoiceActivity : Activity() {
    private lateinit var transcript: LinearLayout
    private lateinit var transcriptScroll: ScrollView
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var sendButton: TextView
    private val h = Handler(Looper.getMainLooper())
    private var thinking = false

    private val backgroundColor = Color.rgb(8, 18, 30)
    private val panelColor = Color.rgb(19, 34, 49)
    private val cyan = Color.rgb(0, 229, 255)
    private val textColor = Color.rgb(235, 244, 250)
    private val mutedColor = Color.rgb(151, 171, 187)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Jarvis.init(applicationContext)
        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(12))
            setBackgroundColor(backgroundColor)
        }

        override fun onNewIntent(intent: Intent) {
            super.onNewIntent(intent)
            setIntent(intent)
            input.post {
                input.requestFocus()
                getSystemService(InputMethodManager::class.java)
                    .showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val avatar = TextView(this).apply {
            text = "J"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(backgroundColor)
            background = rounded(cyan, 28)
        }
        header.addView(avatar, LinearLayout.LayoutParams(dp(52), dp(52)))
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        heading.addView(TextView(this).apply {
            text = "Jarvis"
            textSize = 23f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
        })
        heading.addView(TextView(this).apply {
            text = "Your assistant"
            textSize = 14f
            setTextColor(mutedColor)
        })
        header.addView(heading)
        root.addView(header)

        status = TextView(this).apply {
            text = "READY  ·  Dictate with your active keyboard"
            textSize = 12f
            setTextColor(cyan)
            setPadding(0, dp(18), 0, dp(10))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        root.addView(status)

        transcript = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(12))
        }
        transcriptScroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(transcript)
        }
        root.addView(transcriptScroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        appendMessage("JARVIS", "Hi, ${Jarvis.user(this)}. What can I help you with?")

        val suggestions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(12))
        }
        listOf("Phone status", "Daily briefing", "Help").forEach { prompt ->
            val chip = TextView(this).apply {
                text = prompt
                textSize = 13f
                setTextColor(textColor)
                background = rounded(panelColor, 24)
                setPadding(dp(13), dp(9), dp(13), dp(9))
                setOnClickListener { answer(prompt) }
            }
            val chipParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            chipParams.marginEnd = dp(8)
            suggestions.addView(chip, chipParams)
        }
        root.addView(suggestions)

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        input = EditText(this).apply {
            hint = "Ask Jarvis or dictate with your keyboard…"
            setHintTextColor(mutedColor)
            setTextColor(textColor)
            textSize = 16f
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEND
            background = rounded(panelColor, 18)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    send()
                    true
                } else false
            }
        }
        composer.addView(input, LinearLayout.LayoutParams(0, dp(52), 1f))
        sendButton = TextView(this).apply {
            text = "Send"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(backgroundColor)
            background = rounded(cyan, 18)
            setPadding(dp(18), 0, dp(18), 0)
            setOnClickListener { send() }
        }
        val sendParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dp(52)
        ).apply { marginStart = dp(8) }
        composer.addView(sendButton, sendParams)
        root.addView(composer)

        val keyboardActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(8), 0, 0)
        }
        keyboardActions.addView(actionLabel("Switch keyboard") {
            input.requestFocus()
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
        })
        keyboardActions.addView(actionLabel("Keyboard settings") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        root.addView(keyboardActions)
        setContentView(root)

        input.post {
            input.requestFocus()
            getSystemService(InputMethodManager::class.java)
                .showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun actionLabel(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 12f
        setTextColor(mutedColor)
        setPadding(dp(12), dp(8), dp(4), dp(4))
        setOnClickListener { action() }
    }

    private fun appendMessage(speaker: String, message: String) {
        val isUser = speaker == "YOU"
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (isUser) Gravity.END else Gravity.START
            setPadding(0, 0, 0, dp(12))
        }
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(if (isUser) Color.rgb(15, 75, 91) else panelColor, 20)
            setPadding(dp(15), dp(11), dp(15), dp(11))
        }
        bubble.addView(TextView(this).apply {
            text = speaker
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (isUser) cyan else mutedColor)
        })
        bubble.addView(TextView(this).apply {
            text = message
            textSize = 16f
            setTextColor(textColor)
            setPadding(0, dp(4), 0, 0)
            maxWidth = dp(300)
        })
        row.addView(bubble)
        transcript.addView(row, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        transcriptScroll.post { transcriptScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun send() {
        if (thinking) return
        val text = input.text.toString().trim()
        if (text.isNotEmpty()) {
            input.setText("")
            getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(input.windowToken, 0)
            answer(text)
        }
    }

    private fun answer(text: String) {
        if (thinking) return
        thinking = true
        appendMessage("YOU", text)
        status.text = "THINKING  ·  Jarvis is working"
        sendButton.isEnabled = false
        sendButton.alpha = 0.6f
        PetService.instance?.setJState(2)
        Jarvis.launched = false
        Jarvis.handle(this, text) { reply ->
            if (isFinishing || isDestroyed) return@handle
            appendMessage("JARVIS", reply)
            status.text = "READY  ·  Dictate with your active keyboard"
            sendButton.isEnabled = true
            sendButton.alpha = 1f
            thinking = false
            PetService.instance?.setJState(0)
            PetService.instance?.say(reply, 8000)
            Jarvis.speak(this, reply)
            if (Jarvis.launched) {
                Jarvis.launched = false
                h.postDelayed({ finish() }, 900)
            }
        }
    }

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    override fun onDestroy() {
        PetService.instance?.setJState(0)
        super.onDestroy()
    }
}
