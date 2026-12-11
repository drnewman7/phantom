package dev.phantom.app.runtime

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.view.WindowInsets
import android.widget.TextView

/**
 * Manifest placeholder that runs in the ":g0" process.
 *
 * When the hooks work, Android asks for this class but PhantomInstrumentation hands back the
 * guest's Activity instead, so this code never runs. If you see this screen, the swap failed.
 */
class StubActivity0 : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PhantomLog.append(this, "StubActivity0 itself was created: guest swap did NOT happen")
        val view = TextView(this).apply {
            text = "Stub reached.\nThe guest Activity was not swapped in.\nOpen PHANTOM and check the log."
            textSize = 16f
            typeface = Typeface.MONOSPACE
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
