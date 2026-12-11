package dev.phantom.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Typeface
import android.os.Bundle
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import dev.phantom.app.runtime.PhantomLog

class LogActivity : Activity() {
    private lateinit var logView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        logView = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val copy = Button(this).apply {
            text = "Copy log"
            setOnClickListener {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("phantom-log", PhantomLog.read(context)))
                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
            }
        }
        val clear = Button(this).apply {
            text = "Clear log"
            setOnClickListener { PhantomLog.clear(context); refresh() }
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(copy)
            addView(clear)
            addView(logView)
        }
        setContentView(
            ScrollView(this).apply {
                addView(column)
                setOnApplyWindowInsetsListener { v, insets ->
                    val bars = insets.getInsets(WindowInsets.Type.systemBars())
                    val pad = (16 * resources.displayMetrics.density).toInt()
                    v.setPadding(bars.left + pad, bars.top + pad, bars.right + pad, bars.bottom + pad)
                    insets
                }
            },
        )
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        logView.text = PhantomLog.read(this)
    }
}
