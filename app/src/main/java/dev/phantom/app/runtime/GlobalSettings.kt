package dev.phantom.app.runtime

import android.content.Context
import java.io.File
import java.util.Properties

/** PHANTOM-wide choices, and the defaults every newly added app starts with. */
class GlobalSettings(
    var animatedBackground: Boolean = true,
    var defaultAndroidIdMode: String = "fake",
    var defaultHidePackages: Boolean = true,
    var defaultSpoofDevice: Boolean = false,
    var proxy: ProxyConfig = ProxyConfig(),
)

internal fun putProxy(p: Properties, prefix: String, c: ProxyConfig) {
    p.setProperty("$prefix.type", c.type)
    p.setProperty("$prefix.host", c.host)
    p.setProperty("$prefix.port", c.port.toString())
    p.setProperty("$prefix.user", c.user)
    p.setProperty("$prefix.pass", c.pass)
}

internal fun getProxy(p: Properties, prefix: String): ProxyConfig = ProxyConfig(
    type = p.getProperty("$prefix.type") ?: "none",
    host = p.getProperty("$prefix.host") ?: "",
    port = p.getProperty("$prefix.port")?.toIntOrNull() ?: 0,
    user = p.getProperty("$prefix.user") ?: "",
    pass = p.getProperty("$prefix.pass") ?: "",
)

object GlobalStore {
    private fun file(context: Context) = File(context.filesDir, "global.properties")

    @Synchronized
    fun load(context: Context): GlobalSettings {
        val g = GlobalSettings()
        val f = file(context)
        if (!f.exists()) return g
        try {
            val p = Properties().apply { f.inputStream().use { load(it) } }
            g.animatedBackground = p.getProperty("animatedBackground") != "false"
            g.defaultAndroidIdMode = p.getProperty("defaultAndroidIdMode") ?: "fake"
            g.defaultHidePackages = p.getProperty("defaultHidePackages") != "false"
            g.defaultSpoofDevice = p.getProperty("defaultSpoofDevice") == "true"
            g.proxy = getProxy(p, "proxy")
        } catch (_: Exception) {
        }
        return g
    }

    @Synchronized
    fun save(context: Context, g: GlobalSettings) {
        val p = Properties()
        p.setProperty("animatedBackground", g.animatedBackground.toString())
        p.setProperty("defaultAndroidIdMode", g.defaultAndroidIdMode)
        p.setProperty("defaultHidePackages", g.defaultHidePackages.toString())
        p.setProperty("defaultSpoofDevice", g.defaultSpoofDevice.toString())
        putProxy(p, "proxy", g.proxy)
        file(context).outputStream().use { p.store(it, null) }
    }
}
