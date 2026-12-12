package dev.phantom.app

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import dev.phantom.app.runtime.GlobalStore
import dev.phantom.app.runtime.ProxyConfig
import dev.phantom.app.runtime.ProxyHook
import dev.phantom.app.runtime.SettingsStore
import kotlin.concurrent.thread

/** Edit one proxy: PHANTOM's global one, or a single app's own (when started with an app package). */
class ProxyActivity : Activity() {

    private var pkg: String? = null
    private var type = "none"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pkg = intent.getStringExtra("pkg")
        val current = pkg?.let { SettingsStore.load(this, it).proxy } ?: GlobalStore.load(this).proxy
        type = if (current.type == "none") "http" else current.type

        val host = Ui.input(this, "Proxy host or IP", current.host)
        val port = Ui.input(this, "Port", if (current.port > 0) current.port.toString() else "", number = true)
        val user = Ui.input(this, "Username (optional)", current.user)
        val pass = Ui.input(this, "Password (optional)", current.pass, password = true)
        val result: TextView = Ui.text(this, "", 13f, Ui.MUTED)

        lateinit var typeButton: android.widget.Button
        fun typeLabel() = "Type: " + if (type == "socks5") "SOCKS5 (tap to change)" else "HTTP (tap to change)"
        typeButton = Ui.button(this, typeLabel()) {
            type = if (type == "http") "socks5" else "http"
            typeButton.text = typeLabel()
        }

        fun read() = ProxyConfig(
            type = type,
            host = host.text.toString().trim(),
            port = port.text.toString().trim().toIntOrNull() ?: 0,
            user = user.text.toString(),
            pass = pass.text.toString(),
        )

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(Ui.text(context, if (pkg == null) "Global proxy" else "App proxy", 26f, Ui.TEXT, bold = true))
            addView(Ui.text(context, "Used by every app set to \"Use global\", and as the default.", 13f, Ui.MUTED).apply {
                visibility = if (pkg == null) android.view.View.VISIBLE else android.view.View.GONE
            })
            addView(Ui.gap(context, 14))
            addView(Ui.fullWidth(context, typeButton))
            addView(Ui.fullWidth(context, host, 10))
            addView(Ui.fullWidth(context, port, 10))
            addView(Ui.fullWidth(context, user, 10))
            addView(Ui.fullWidth(context, pass, 10))
            addView(Ui.fullWidth(context, result, 14))
            addView(Ui.fullWidth(context, Ui.button(context, "Test connection") {
                val cfg = read()
                if (!cfg.enabled) {
                    result.text = "Enter a host and a port first."
                } else {
                    result.text = "Testing..."
                    thread {
                        val answer = ProxyHook.test(cfg)
                        runOnUiThread { result.text = answer }
                    }
                }
            }, 12))
            addView(Ui.fullWidth(context, Ui.button(context, "Save", primary = true) {
                val cfg = read()
                val p = pkg
                if (p == null) {
                    val g = GlobalStore.load(context)
                    g.proxy = cfg
                    GlobalStore.save(context, g)
                } else {
                    val s = SettingsStore.load(context, p)
                    s.proxy = cfg
                    s.proxyMode = "custom"
                    SettingsStore.save(context, p, s)
                }
                Toast.makeText(context, "Saved. Takes effect the next time you tap Run.", Toast.LENGTH_LONG).show()
                finish()
            }, 8))
            addView(Ui.fullWidth(context, Ui.button(context, "Clear proxy", danger = true) {
                val p = pkg
                if (p == null) {
                    val g = GlobalStore.load(context)
                    g.proxy = ProxyConfig()
                    GlobalStore.save(context, g)
                } else {
                    val s = SettingsStore.load(context, p)
                    s.proxy = ProxyConfig()
                    SettingsStore.save(context, p, s)
                }
                finish()
            }, 8))
            addView(Ui.gap(context, 14))
            addView(Ui.text(context, "Login details are stored in PHANTOM's private storage, not encrypted. Web traffic is sent to your proxy by host name, so the proxy does the DNS lookup.", 12f, Ui.MUTED))
        }
        setContentView(Ui.screen(this, ScrollView(this).apply { addView(column) }))
        Motion.rise((0 until column.childCount).map { column.getChildAt(it) })
    }
}
