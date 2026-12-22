package com.example.pocketpet

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.inputmethod.EditorInfo
import android.widget.*

class VoiceActivity : Activity(), RecognitionListener {
    private var sr: SpeechRecognizer? = null
    private lateinit var status: TextView
    private lateinit var heard: TextView
    private lateinit var input: EditText
    private val h = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setFinishOnTouchOutside(true)
        Jarvis.init(applicationContext)
        val cyan = Color.rgb(0, 229, 255)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40); setBackgroundColor(Color.rgb(8, 22, 38)) }
        status = TextView(this).apply { text = "Jarvis"; textSize = 20f; setTextColor(cyan) }
        heard = TextView(this).apply { textSize = 16f; setTextColor(Color.WHITE); setPadding(0, 12, 0, 12) }
        input = EditText(this).apply {
            hint = "…or type a command"; setHintTextColor(Color.GRAY); setTextColor(Color.WHITE); setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, _, _ -> send(); true }
        }
        col.addView(status); col.addView(heard); col.addView(input)
        col.addView(Button(this).apply { text = "🎤 Speak"; setOnClickListener { startListen() } })
        col.addView(Button(this).apply { text = "Send"; setOnClickListener { send() } })
        setContentView(col)
        startListen()
    }

    private fun send() {
        val t = input.text.toString().trim()
        if (t.isNotEmpty()) { input.setText(""); run(t) }
    }

    private fun startListen() {
        Jarvis.stopSpeaking()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { status.text = "No speech service on this phone. Type instead."; return }
        sr?.destroy()
        sr = SpeechRecognizer.createSpeechRecognizer(this)
        sr?.setRecognitionListener(this)
        sr?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1))
        status.text = "Listening…"
        PetService.instance?.setJState(1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == 7 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) startListen()
        else status.text = "Mic permission needed. Type instead."
    }

    private fun run(text: String) {
        heard.text = "“$text”"
        status.text = "Thinking…"
        PetService.instance?.setJState(2)
        Jarvis.launched = false
        Jarvis.handle(this, text) { reply ->
            status.text = reply
            PetService.instance?.setJState(0)
            PetService.instance?.say(reply, 8000)
            Jarvis.speak(this, reply)
            if (Jarvis.launched) { Jarvis.launched = false; h.postDelayed({ finish() }, 900) }
        }
    }

    override fun onReadyForSpeech(p: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(v: Float) {}
    override fun onBufferReceived(b: ByteArray?) {}
    override fun onEndOfSpeech() { status.text = "Thinking…" }
    override fun onError(e: Int) {
        status.text = if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) "Didn't catch that. Tap Speak." else "Speech error $e. Type instead."
        PetService.instance?.setJState(0)
    }
    override fun onResults(r: Bundle?) {
        val t = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
        if (t != null) run(t) else status.text = "Didn't catch that."
    }
    override fun onPartialResults(r: Bundle?) {
        r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { heard.text = "“$it”" }
    }
    override fun onEvent(t: Int, b: Bundle?) {}

    override fun onDestroy() {
        sr?.destroy()
        PetService.instance?.setJState(0)
        super.onDestroy()
    }
}
