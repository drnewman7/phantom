package dev.phantom.app.runtime

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.view.WindowInsets
import android.widget.TextView

/**
 * Manifest placeholders, one per guest slot, each in its own process (":g0".. ":g3").
 * When the hooks work, Android asks for one of these but PhantomInstrumentation returns the
 * guest's Activity instead, so this code never runs. If you see this screen, the swap failed.
 */
abstract class StubBase : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PhantomLog.append(this, "${javaClass.simpleName} itself was created: guest swap did NOT happen")
        val view = TextView(this).apply {
            text = "Could not start this app inside PHANTOM.\n\n" + PhantomLog.tail(context, 14)
            textSize = 12f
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

class StubActivity0 : StubBase()
class StubActivity1 : StubBase()
class StubActivity2 : StubBase()
class StubActivity3 : StubBase()
class StubActivity4 : StubBase()
class StubActivity5 : StubBase()
class StubActivity6 : StubBase()
class StubActivity7 : StubBase()
class StubActivity8 : StubBase()
class StubActivity9 : StubBase()
