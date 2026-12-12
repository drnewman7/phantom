package dev.phantom.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import dev.phantom.app.runtime.GlobalStore
import dev.phantom.app.runtime.GuestControl
import dev.phantom.app.runtime.SettingsStore
import dev.phantom.app.runtime.SlotTable

class SettingsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val g = GlobalStore.load(this)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(Ui.text(this, "Settings", 28f, Ui.TEXT, bold = true))
        column.addView(Ui.gap(this, 14))

        column.addView(Ui.card(this).apply {
            addView(Ui.text(context, "Look", 16f, Ui.TEXT, bold = true))
            addView(Ui.toggle(context, "Animated background", "Slowly drifting light behind the panels. Turn off to save battery.", g.animatedBackground) {
                g.animatedBackground = it
                GlobalStore.save(context, g)
            })
        })

        column.addView(Ui.card(this).apply {
            addView(Ui.text(context, "Defaults for new apps", 16f, Ui.TEXT, bold = true))
            addView(Ui.text(context, "Each app can still change these on its own page.", 12f, Ui.MUTED))
            addView(Ui.fullWidth(context, Ui.button(context, "android_id: " + when (g.defaultAndroidIdMode) {
                "fake" -> "Fake (tap to change)"
                "hidden" -> "Hidden (tap to change)"
                else -> "Real (tap to change)"
            }) {
                g.defaultAndroidIdMode = when (g.defaultAndroidIdMode) { "fake" -> "hidden"; "hidden" -> "real"; else -> "fake" }
                GlobalStore.save(context, g)
                render()
            }, 10))
            addView(Ui.toggle(context, "Hide installed apps", "New apps see only system apps.", g.defaultHidePackages) {
                g.defaultHidePackages = it
                GlobalStore.save(context, g)
            })
            addView(Ui.toggle(context, "Fake device model", "New apps see a made-up phone model.", g.defaultSpoofDevice) {
                g.defaultSpoofDevice = it
                GlobalStore.save(context, g)
            })
        })

        column.addView(Ui.card(this).apply {
            addView(Ui.text(context, "Global proxy", 16f, Ui.TEXT, bold = true))
            addView(Ui.text(context, "Now: " + (if (g.proxy.enabled) g.proxy.label() else "none"), 14f, Ui.ACCENT, bold = true))
            addView(Ui.fullWidth(context, Ui.button(context, "Edit global proxy") {
                startActivity(Intent(context, ProxyActivity::class.java))
            }, 10))
        })

        column.addView(Ui.card(this).apply {
            addView(Ui.text(context, "Identities", 16f, Ui.TEXT, bold = true))
            addView(Ui.fullWidth(context, Ui.button(context, "New identity for every app") {
                val apps = SlotTable.all(context).values
                apps.forEach { pkg ->
                    val s = SettingsStore.load(context, pkg)
                    s.generation += 1
                    SettingsStore.save(context, pkg, s)
                }
                Toast.makeText(context, "${apps.size} apps got a new identity", Toast.LENGTH_SHORT).show()
            }, 10))
            addView(Ui.fullWidth(context, Ui.button(context, "Remove all apps from PHANTOM", danger = true) {
                AlertDialog.Builder(this@SettingsActivity)
                    .setTitle("Remove everything?")
                    .setMessage("Wipes every app's data, identity and settings inside PHANTOM. Your real apps stay installed.")
                    .setPositiveButton("Remove all") { _, _ ->
                        SlotTable.all(this@SettingsActivity).values.toList().forEach { GuestControl.remove(this@SettingsActivity, it) }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }, 8))
        })

        column.addView(Ui.card(this).apply {
            addView(Ui.text(context, "Help and diagnostics", 16f, Ui.TEXT, bold = true))
            addView(Ui.fullWidth(context, Ui.button(context, "Open log") {
                startActivity(Intent(context, LogActivity::class.java))
            }, 10))
            val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "?" }
            addView(Ui.gap(context, 10))
            addView(Ui.text(context, "PHANTOM $version", 13f, Ui.TEXT))
            addView(Ui.text(
                context,
                "PHANTOM runs apps inside its own processes on your phone's own system, with fake identifiers and a private data folder. It is a privacy layer, not a security boundary: an app that bypasses PHANTOM's hooks can still see more, and servers can still see what you send them. Nothing here makes you anonymous.",
                12f, Ui.MUTED,
            ))
        })

        setContentView(Ui.screen(this, ScrollView(this).apply { addView(column) }))
        Motion.rise((0 until column.childCount).map { column.getChildAt(it) })
    }
}
