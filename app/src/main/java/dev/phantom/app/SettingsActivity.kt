package dev.phantom.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import dev.phantom.app.runtime.AppLock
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
        if (AppLock.gate(this)) setContentView(android.view.View(this).apply { setBackgroundColor(Ui.BG) }) else render()
    }

    private fun askPin() {
        val input = android.widget.EditText(this).apply {
            hint = "New PIN (4 to 12 digits)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this).setTitle("Set a PIN").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val pin = input.text.toString()
                if (pin.length !in 4..12) Toast.makeText(this, "Use 4 to 12 digits", Toast.LENGTH_LONG).show()
                else { AppLock.setPin(this, pin); render() }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun render() {
        if (AppLock.needsUnlock(this)) return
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
            addView(Ui.text(context, "App lock", 16f, Ui.TEXT, bold = true))
            addView(Ui.text(context, if (AppLock.enabled(context)) "PHANTOM asks for your PIN when you open it." else "Ask for a PIN before PHANTOM opens.", 12f, Ui.MUTED))
            addView(Ui.fullWidth(context, Ui.button(context, if (AppLock.enabled(context)) "Change PIN" else "Set PIN") { askPin() }, 10))
            if (AppLock.enabled(context)) {
                addView(Ui.toggle(context, "Use fingerprint", "Unlock with your fingerprint. The PIN still works.", AppLock.fingerprintEnabled(context)) {
                    AppLock.setFingerprint(context, it)
                })
                addView(Ui.fullWidth(context, Ui.button(context, "Turn off lock", danger = true) { AppLock.clear(context); render() }, 8))
            }
            addView(Ui.text(context, "The lock protects PHANTOM's screens and shortcuts. It does not encrypt the apps' data files.", 12f, Ui.MUTED))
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
            addView(Ui.text(context, "What Android lets PHANTOM use", 16f, Ui.TEXT, bold = true))
            addView(Ui.text(context, "All apps inside PHANTOM share PHANTOM's real Android permissions. If one says Yes, an app that skips PHANTOM's checks can still reach it. For a hard block, keep it at No.", 12f, Ui.MUTED))
            addView(Ui.gap(context, 8))
            dev.phantom.app.runtime.PermissionGroups.all.forEach { group ->
                val granted = group.perms.any { checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }
                addView(Ui.text(context, group.title + ":  " + if (granted) "Yes (open to apps)" else "No (blocked)", 13f, if (granted) Ui.DANGER else Ui.GOOD))
            }
            addView(Ui.fullWidth(context, Ui.button(context, "Open Android permission settings") {
                startActivity(
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(android.net.Uri.parse("package:$packageName")),
                )
            }, 10))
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
