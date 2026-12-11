package dev.phantom.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import dev.phantom.app.runtime.Guests
import dev.phantom.app.runtime.IdentityStore
import dev.phantom.app.runtime.PhantomLog
import dev.phantom.app.runtime.StubActivity0

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var logView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        status = TextView(this).apply { textSize = 14f; typeface = Typeface.MONOSPACE }
        logView = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val launch = Button(this).apply {
            text = "Launch sample guest"
            setOnClickListener { launchGuest() }
        }
        val copyLog = Button(this).apply {
            text = "Copy log"
            setOnClickListener {
                val cb = getSystemService(ClipboardManager::class.java)
                cb.setPrimaryClip(ClipData.newPlainText("phantom-log", PhantomLog.read(context)))
                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
            }
        }
        val clearLog = Button(this).apply {
            text = "Clear log"
            setOnClickListener { PhantomLog.clear(context); refresh() }
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(status)
            addView(launch)
            addView(copyLog)
            addView(clearLog)
            addView(logView)
        }
        val scroll = ScrollView(this).apply {
            addView(column)
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                val pad = (16 * resources.displayMetrics.density).toInt()
                v.setPadding(bars.left + pad, bars.top + pad, bars.right + pad, bars.bottom + pad)
                insets
            }
        }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun guestInstalled(): Boolean =
        try {
            packageManager.getPackageInfo(Guests.SAMPLE_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    private fun refresh() {
        val fake = IdentityStore.fakeAndroidId(this, Guests.SAMPLE_PACKAGE)
        status.text = buildString {
            append("PHANTOM 0.0.2 (spike)\n\n")
            append("sample guest installed: ").append(if (guestInstalled()) "yes" else "NO - install guest-debug.apk").append('\n')
            append("fake android_id for guest:\n  ").append(fake).append("\n\nlog:\n")
        }
        logView.text = PhantomLog.read(this)
    }

    private fun launchGuest() {
        if (!guestInstalled()) {
            Toast.makeText(this, "Install guest-debug.apk first", Toast.LENGTH_LONG).show()
            return
        }
        PhantomLog.append(this, "launch requested")
        val intent = Intent().setClassName(packageName, StubActivity0::class.java.name)
            .putExtra(Guests.EXTRA_GUEST_PACKAGE, Guests.SAMPLE_PACKAGE)
            .putExtra(Guests.EXTRA_GUEST_CLASS, Guests.SAMPLE_ACTIVITY)
        startActivity(intent)
    }
}
