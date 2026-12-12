package dev.phantom.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.content.ClipboardManager
import android.os.Bundle
import android.text.format.Formatter
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import android.content.pm.PackageManager
import dev.phantom.app.runtime.Compat
import dev.phantom.app.runtime.VirtualApps
import dev.phantom.app.runtime.DeviceProfiles
import dev.phantom.app.runtime.PermGroup
import dev.phantom.app.runtime.PermissionGroups
import dev.phantom.app.runtime.GuestControl
import dev.phantom.app.runtime.GuestSettings
import dev.phantom.app.runtime.IdentityStore
import dev.phantom.app.runtime.SettingsStore
import dev.phantom.app.runtime.SlotTable

class AppDetailActivity : Activity() {

    private lateinit var pkg: String
    private lateinit var settings: GuestSettings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pkg = intent.getStringExtra("pkg") ?: run { finish(); return }
        render()
    }

    private fun save() = SettingsStore.save(this, pkg, settings)

    private fun render() {
        settings = SettingsStore.load(this, pkg)
        val label = VirtualApps.label(this, pkg) ?: try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { pkg }
        val slot = SlotTable.slotOf(this, pkg)

        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Header
        val icon = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 64), Ui.dp(context, 64))
            try { setImageDrawable(if (VirtualApps.has(context, pkg)) VirtualApps.icon(context, pkg) else packageManager.getApplicationIcon(pkg)) } catch (_: Exception) {}
        }
        val names = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = Ui.dp(context, 16) }
            addView(Ui.text(context, label, 22f, Ui.TEXT, bold = true))
            addView(Ui.text(context, pkg, 12f, Ui.MUTED))
            addView(Ui.text(context, if (slot != null) "Slot ${slot + 1}" else "No slot yet", 12f, Ui.GOOD))
        }
        column.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(icon)
            addView(names)
        })
        column.addView(Ui.gap(this, 16))

        // Run / Stop
        column.addView(Ui.fullWidth(this, Ui.button(this, "Run in PHANTOM", primary = true) {
            val error = GuestControl.launch(this, pkg)
            if (error != null) Toast.makeText(this, error, Toast.LENGTH_LONG).show() else render()
        }))
        column.addView(Ui.fullWidth(this, Ui.button(this, "Stop") {
            val stopped = GuestControl.stop(this, pkg)
            Toast.makeText(this, if (stopped) "Stopped" else "Not running", Toast.LENGTH_SHORT).show()
        }, 8))
        column.addView(Ui.gap(this, 16))

        // Identity card
        val fakeId = IdentityStore.fakeAndroidId(this, pkg, settings.generation)
        val identity = Ui.card(this).apply {
            addView(Ui.text(context, "Identity", 16f, Ui.TEXT, bold = true))
            addView(Ui.text(context, "What this app sees instead of your real android_id. Simulated, not genuine.", 12f, Ui.MUTED))
            addView(Ui.gap(context, 8))
            when (settings.androidIdMode) {
                "fake" -> addView(Ui.text(context, fakeId, 18f, Ui.ACCENT, bold = true, mono = true).apply {
                    setTextIsSelectable(true)
                })
                "hidden" -> addView(Ui.text(context, "Hidden: the app gets no android_id", 15f, Ui.ACCENT, bold = true))
                else -> addView(Ui.text(context, "Real android_id is visible to this app", 15f, Ui.DANGER, bold = true))
            }
            addView(Ui.fullWidth(context, Ui.button(context, "android_id: " + when (settings.androidIdMode) {
                "fake" -> "Fake (tap to change)"
                "hidden" -> "Hidden (tap to change)"
                else -> "Real (tap to change)"
            }) {
                settings.androidIdMode = when (settings.androidIdMode) { "fake" -> "hidden"; "hidden" -> "real"; else -> "fake" }
                save()
                render()
            }, 8))
            addView(Ui.text(context, "Identity #${settings.generation + 1}", 12f, Ui.MUTED))
            addView(Ui.fullWidth(context, Ui.button(context, "New identity") {
                settings.generation += 1
                save()
                Toast.makeText(this@AppDetailActivity, "New identity. Run the app again to use it.", Toast.LENGTH_LONG).show()
                render()
            }, 12))
            addView(Ui.fullWidth(context, Ui.button(context, "Copy android_id") {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("android_id", fakeId))
                Toast.makeText(this@AppDetailActivity, "Copied", Toast.LENGTH_SHORT).show()
            }, 8))
        }
        column.addView(identity)

        // Privacy card
        val privacy = Ui.card(this).apply {
            addView(Ui.text(context, "Identifier shield", 16f, Ui.TEXT, bold = true))
            addView(toggle("Block advertising ID", "Answers like a user who opted out: an all-zero ID.", settings.blockAdId) {
                settings.blockAdId = it; save()
            })
            addView(toggle("Block Google device ID", "Stops the app reading Google's hidden device ID (GSF).", settings.blockGsf) {
                settings.blockGsf = it; save()
            })
            addView(toggle("Hide installed apps", "The app sees only system apps, not what you installed.", settings.hidePackages) {
                settings.hidePackages = it; save()
            })
            addView(toggle("Fake device model", "Show a made-up phone model. Some apps break with this on.", settings.spoofDevice) {
                settings.spoofDevice = it; save(); render()
            })
            if (settings.spoofDevice) {
                val current = if (settings.deviceProfile == "auto") "Random for each identity"
                else DeviceProfiles.byId(settings.deviceProfile)?.name ?: "Random for each identity"
                addView(Ui.fullWidth(context, Ui.button(context, "Device: $current") { pickProfile() }, 8))
            }
            addView(Ui.gap(context, 8))
            addView(Ui.text(context, "IMEI and serial are already blocked by Android for every app.", 12f, Ui.MUTED))
            addView(Ui.text(context, "Changes apply the next time you tap Run.", 12f, Ui.MUTED))
        }
        column.addView(privacy)

        // Data card
        val size = Formatter.formatShortFileSize(this, GuestControl.dataSize(this, pkg))
        val data = Ui.card(this).apply {
            addView(Ui.text(context, "Data", 16f, Ui.TEXT, bold = true))
            addView(Ui.text(context, "Files this app saved inside PHANTOM: $size", 12f, Ui.MUTED))
            addView(Ui.fullWidth(context, Ui.button(context, "Clear app data", danger = true) {
                AlertDialog.Builder(this@AppDetailActivity)
                    .setTitle("Clear data?")
                    .setMessage("Deletes everything $label saved inside PHANTOM, including logins. Your real app is not touched.")
                    .setPositiveButton("Clear") { _, _ -> GuestControl.clearData(this@AppDetailActivity, pkg); render() }
                    .setNegativeButton("Cancel", null)
                    .show()
            }, 12))
            addView(Ui.fullWidth(context, Ui.button(context, "Remove from PHANTOM", danger = true) {
                AlertDialog.Builder(this@AppDetailActivity)
                    .setTitle("Remove from PHANTOM?")
                    .setMessage("Wipes $label's data, identity and settings inside PHANTOM and frees its slot. The real app stays installed on your phone.")
                    .setPositiveButton("Remove") { _, _ ->
                        GuestControl.remove(this@AppDetailActivity, pkg)
                        finish()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }, 8))
            if (slot != null) {
                addView(Ui.fullWidth(context, Ui.button(context, "Free slot ${slot + 1}") {
                    GuestControl.stop(this@AppDetailActivity, pkg)
                    SlotTable.release(this@AppDetailActivity, pkg)
                    render()
                }, 8))
            }
        }
        column.addView(data)

        // Permission manager
        val perms = Ui.card(this).apply {
            addView(Ui.text(context, "Permissions", 16f, Ui.TEXT, bold = true))
            addView(Ui.text(context, "Everything starts blocked. PHANTOM enforces this inside its own space.", 12f, Ui.MUTED))
            PermissionGroups.all.forEach { g ->
                addView(toggle(g.title, g.desc, g.id in settings.allowedGroups) { on ->
                    if (on) {
                        settings.allowedGroups.add(g.id)
                    } else {
                        settings.allowedGroups.remove(g.id)
                    }
                    save()
                    if (on) requestRealPermissions(g)
                })
            }
            addView(Ui.gap(context, 8))
            addView(Ui.text(context, "Always blocked: phone, SMS, call log, accounts, body sensors.", 12f, Ui.MUTED))
            addView(Ui.text(context, "Android shares one permission set across all apps in PHANTOM, so this is PHANTOM's own layer.", 12f, Ui.MUTED))
        }
        column.addView(perms)

        // Compatibility report
        val compat = Ui.card(this).apply {
            addView(Ui.text(context, "Compatibility", 16f, Ui.TEXT, bold = true))
            Compat.report(this@AppDetailActivity, pkg).forEach { addView(Ui.text(context, it, 12f, Ui.MUTED)) }
        }
        column.addView(compat)

        // Network card
        val effective = SettingsStore.effectiveProxy(this, settings)
        column.addView(Ui.card(this).apply {
            addView(Ui.text(context, "Network", 16f, Ui.TEXT, bold = true))
            addView(Ui.text(context, "Route this app's web traffic through a proxy.", 12f, Ui.MUTED))
            addView(Ui.gap(context, 6))
            addView(Ui.text(context, "Now: " + (effective?.label() ?: "direct connection"), 15f, Ui.ACCENT, bold = true))
            addView(Ui.fullWidth(context, Ui.button(context, "Proxy: " + when (settings.proxyMode) {
                "off" -> "Off (tap to change)"
                "custom" -> "Custom (tap to change)"
                else -> "Use global (tap to change)"
            }) {
                settings.proxyMode = when (settings.proxyMode) { "global" -> "custom"; "custom" -> "off"; else -> "global" }
                save()
                render()
            }, 10))
            if (settings.proxyMode == "custom") {
                addView(Ui.fullWidth(context, Ui.button(context, "Edit proxy") {
                    startActivity(Intent(this@AppDetailActivity, ProxyActivity::class.java).putExtra("pkg", pkg))
                }, 8))
            }
            addView(Ui.gap(context, 8))
            addView(Ui.text(context, "Covers apps that use Android's normal web networking. Apps with their own native network code can bypass it until PHANTOM's VPN engine ships.", 12f, Ui.MUTED))
        })

        val scroll = ScrollView(this).apply { addView(column) }
        setContentView(Ui.screen(this, scroll))
        Motion.rise((0 until column.childCount).map { column.getChildAt(it) })
    }

    private fun requestRealPermissions(g: PermGroup) {
        val missing = g.perms.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)
    }

    private fun toggle(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val ctx = this
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 4))
            val texts = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(Ui.text(ctx, title, 15f, Ui.TEXT))
                addView(Ui.text(ctx, desc, 12f, Ui.MUTED))
            }
            addView(texts)
            addView(Switch(ctx).apply {
                isChecked = checked
                thumbTintList = android.content.res.ColorStateList.valueOf(Ui.TEXT)
                trackTintList = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(Ui.ACCENT, 0x55FFFFFF),
                )
                setOnCheckedChangeListener { _, value -> onChange(value) }
            })
        }
    }

    private fun pickProfile() {
        val ids = listOf("auto") + DeviceProfiles.all.map { it.id }
        val names = listOf("Random for each identity") + DeviceProfiles.all.map { it.name }
        AlertDialog.Builder(this)
            .setTitle("Device model")
            .setItems(names.toTypedArray()) { _, which ->
                settings.deviceProfile = ids[which]
                save()
                render()
            }
            .show()
    }
}
