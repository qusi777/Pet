package com.example.pocketpet

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.widget.*

class InputActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val mode = intent.getStringExtra("mode") ?: "note"
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40) }
        col.addView(TextView(this).apply { text = if (mode == "note") "New note / todo" else "New reminder"; textSize = 18f })
        val msg = EditText(this).apply { hint = if (mode == "note") "What to remember?" else "Remind me to..."; setSingleLine() }
        col.addView(msg)
        val mins = EditText(this).apply { hint = "In how many minutes?"; inputType = InputType.TYPE_CLASS_NUMBER; setSingleLine() }
        if (mode == "remind") col.addView(mins)
        val rep = CheckBox(this).apply { text = "Repeat (same interval)" }
        if (mode == "remind") col.addView(rep)
        col.addView(Button(this).apply {
            text = "Save"
            setOnClickListener {
                val t = msg.text.toString().trim().replace("\n", " ")
                if (t.isNotEmpty()) {
                    if (mode == "note") {
                        val l = Util.notes(this@InputActivity); l.add(t); Util.saveNotes(this@InputActivity, l)
                    } else {
                        val m = (mins.text.toString().toIntOrNull() ?: 10).coerceIn(1, 1440)
                        Util.schedule(this@InputActivity, t, m, if (rep.isChecked) m else 0)
                        Toast.makeText(this@InputActivity, "OK, in $m min" + (if (rep.isChecked) ", repeating" else ""), Toast.LENGTH_SHORT).show()
                    }
                }
                finish()
            }
        })
        setContentView(col)
    }
}
