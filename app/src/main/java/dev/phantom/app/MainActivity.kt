package dev.phantom.app

import android.app.Activity
import android.os.Bundle
import android.view.WindowInsets
import android.widget.TextView

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = TextView(this).apply {
            text = "PHANTOM 0.0.1\nNo guest runtime yet.\nPhase 3: spikes pending."
            textSize = 16f
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                val pad = (16 * resources.displayMetrics.density).toInt()
                v.setPadding(bars.left + pad, bars.top + pad, bars.right + pad, bars.bottom + pad)
                insets
            }
        }
        setContentView(view)
    }
}
