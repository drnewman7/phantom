package dev.phantom.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import dev.phantom.app.runtime.PhantomLog

class LogActivity : Activity() {
    private lateinit var logView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        logView = Ui.text(this, "", 12f, Ui.TEXT, mono = true).apply { setTextIsSelectable(true) }
        val copy = Ui.button(this, "Copy log", primary = true) {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("phantom-log", PhantomLog.read(this)))
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
        }
        val clear = Ui.button(this, "Clear log") { PhantomLog.clear(this); refresh() }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(Ui.fullWidth(context, copy))
            addView(Ui.fullWidth(context, clear, 8))
            addView(Ui.fullWidth(context, Ui.card(context).apply { addView(logView) }, 12))
        }
        setContentView(Ui.screen(this, ScrollView(this).apply { addView(column) }))
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        logView.text = PhantomLog.read(this)
    }
}
