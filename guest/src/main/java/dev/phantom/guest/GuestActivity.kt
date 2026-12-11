package dev.phantom.guest

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.WindowInsets
import android.widget.ScrollView
import android.widget.TextView

/**
 * A tiny stand-in for "a greedy app". It only reads identifiers and shows them.
 * It has no idea whether it runs on its own or inside PHANTOM.
 */
class GuestActivity : Activity() {

    @SuppressLint("HardwareIds")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val androidId = try {
            Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "null"
        } catch (e: Exception) {
            "error (${e.javaClass.simpleName})"
        }
        val packages = try {
            packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(0)).size.toString()
        } catch (e: Exception) {
            "error (${e.javaClass.simpleName})"
        }

        val reportText = buildString {
            append("PHANTOM sample guest 0.0.1\n")
            append("A pretend greedy app. It just reads and shows.\n\n")
            append("process: ").append(Application.getProcessName()).append('\n')
            append("uid: ").append(Process.myUid()).append('\n')
            append("package (as I see it): ").append(packageName).append('\n')
            append("android_id: ").append(androidId).append('\n')
            append("visible_packages: ").append(packages).append('\n')
        }

        val view = TextView(this).apply {
            this.text = reportText
            textSize = 14f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(this).apply {
            addView(view)
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                val pad = (16 * resources.displayMetrics.density).toInt()
                v.setPadding(bars.left + pad, bars.top + pad, bars.right + pad, bars.bottom + pad)
                insets
            }
        }
        setContentView(scroll)
    }
}
