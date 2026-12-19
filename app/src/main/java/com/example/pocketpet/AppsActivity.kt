package com.example.pocketpet

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.*

class AppsActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val pm = packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != packageName }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
        val pkgs = apps.map { it.first }
        val lv = ListView(this)
        lv.choiceMode = ListView.CHOICE_MODE_MULTIPLE
        lv.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_multiple_choice, apps.map { it.second })
        val pinned = Util.pinned(this)
        pkgs.forEachIndexed { i, p -> if (p in pinned) lv.setItemChecked(i, true) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 48, 24, 24) }
        col.addView(TextView(this).apply { text = "Tick up to 8 apps for the pet shelf"; textSize = 16f })
        col.addView(lv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        col.addView(Button(this).apply {
            text = "Save"
            setOnClickListener {
                Util.setPinned(this@AppsActivity, pkgs.filterIndexed { i, _ -> lv.isItemChecked(i) }.take(8))
                finish()
            }
        })
        setContentView(col)
    }
}
