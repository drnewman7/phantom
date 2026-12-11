package dev.phantom.probe

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import java.util.TimeZone

class ProbeActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val reportText = buildReport()

        val reportView = TextView(this).apply {
            text = reportText
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val copyButton = Button(this).apply {
            text = "Copy report"
            setOnClickListener {
                val clipboard = getSystemService(ClipboardManager::class.java)
                clipboard.setPrimaryClip(ClipData.newPlainText("probe", reportText))
                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
            }
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(copyButton)
            addView(reportView)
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

    @SuppressLint("MissingPermission", "HardwareIds")
    private fun buildReport(): String {
        val tm = getSystemService(TelephonyManager::class.java)
        val out = StringBuilder()

        fun add(name: String, value: String) {
            out.append(name).append(": ").append(value).append('\n')
        }

        out.append("PHANTOM Probe 0.0.1\n")
        out.append("What any app on this phone can read.\n\n")

        add("package", packageName)
        add("uid", Process.myUid().toString())
        add("android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        add("android_id", read { Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) })
        add("imei", read { tm.imei })
        add("serial", read { Build.getSerial() })
        add("sim_serial", read { tm.simSerialNumber })
        add("subscriber_id", read { tm.subscriberId })
        add("phone_number", read { tm.line1Number })
        add("modem_count", read { tm.activeModemCount.toString() })
        add("sim_state", read { tm.simState.toString() })
        add("sim_operator", read { tm.simOperatorName })
        add("manufacturer", Build.MANUFACTURER)
        add("brand", Build.BRAND)
        add("model", Build.MODEL)
        add("device", Build.DEVICE)
        add("fingerprint", Build.FINGERPRINT)
        add("locale", Locale.getDefault().toString())
        add("timezone", TimeZone.getDefault().id)
        add(
            "visible_packages",
            read { packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(0)).size.toString() },
        )

        out.append("\n--- hidden API check ---\n")
        out.append(HiddenApiCheck.run())

        return out.toString()
    }

    private fun read(block: () -> String?): String =
        try {
            block() ?: "null"
        } catch (e: SecurityException) {
            "blocked (SecurityException)"
        } catch (e: Exception) {
            "error (${e.javaClass.simpleName})"
        }
}
