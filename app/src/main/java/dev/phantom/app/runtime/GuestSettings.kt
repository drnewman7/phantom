package dev.phantom.app.runtime

import android.content.Context
import java.io.File
import java.util.Properties

/** Per-guest privacy choices. Saved as a small file so guest processes can read it at start-up. */
class GuestSettings(
    var generation: Int = 0,
    /** "fake" shows a made-up android_id, "hidden" shows none, "real" shows the real one. */
    var androidIdMode: String = "fake",
    var blockAdId: Boolean = true,
    var blockGsf: Boolean = true,
    var hidePackages: Boolean = true,
    var spoofDevice: Boolean = false,
    var deviceProfile: String = "auto",
    /** "off", "global" or "custom". */
    var proxyMode: String = "global",
    var proxy: ProxyConfig = ProxyConfig(),
    val allowedGroups: MutableSet<String> = mutableSetOf(),
    var blockClipboard: Boolean = false,
    var blockScreenshots: Boolean = false,
    var hideNetwork: Boolean = true,
    var fakeLocation: Boolean = false,
    var lat: Double = 0.0,
    var lon: Double = 0.0,
)

object SettingsStore {
    private fun file(context: Context, pkg: String): File {
        val dir = File(context.filesDir, "settings").apply { mkdirs() }
        return File(dir, "$pkg.properties")
    }

    @Synchronized
    fun load(context: Context, pkg: String): GuestSettings {
        val g = GlobalStore.load(context)
        val s = GuestSettings(
            androidIdMode = g.defaultAndroidIdMode,
            hidePackages = g.defaultHidePackages,
            spoofDevice = g.defaultSpoofDevice,
        )
        val f = file(context, pkg)
        if (!f.exists()) return s
        try {
            val p = Properties().apply { f.inputStream().use { load(it) } }
            s.generation = p.getProperty("generation")?.toIntOrNull() ?: 0
            s.androidIdMode = p.getProperty("androidIdMode") ?: s.androidIdMode
            s.blockAdId = p.getProperty("blockAdId") != "false"
            s.blockGsf = p.getProperty("blockGsf") != "false"
            s.hidePackages = p.getProperty("hidePackages") != "false"
            s.spoofDevice = p.getProperty("spoofDevice") == "true"
            s.deviceProfile = p.getProperty("deviceProfile") ?: "auto"
            s.proxyMode = p.getProperty("proxyMode") ?: "global"
            s.proxy = getProxy(p, "proxy")
            s.blockClipboard = p.getProperty("blockClipboard") == "true"
            s.blockScreenshots = p.getProperty("blockScreenshots") == "true"
            s.hideNetwork = p.getProperty("hideNetwork") != "false"
            s.fakeLocation = p.getProperty("fakeLocation") == "true"
            s.lat = p.getProperty("lat")?.toDoubleOrNull() ?: 0.0
            s.lon = p.getProperty("lon")?.toDoubleOrNull() ?: 0.0
            p.getProperty("allow")?.split(",")?.filter { it.isNotBlank() }?.let { s.allowedGroups.addAll(it) }
        } catch (_: Exception) {
        }
        return s
    }

    @Synchronized
    fun save(context: Context, pkg: String, s: GuestSettings) {
        val p = Properties()
        p.setProperty("generation", s.generation.toString())
        p.setProperty("androidIdMode", s.androidIdMode)
        p.setProperty("blockAdId", s.blockAdId.toString())
        p.setProperty("blockGsf", s.blockGsf.toString())
        p.setProperty("hidePackages", s.hidePackages.toString())
        p.setProperty("spoofDevice", s.spoofDevice.toString())
        p.setProperty("deviceProfile", s.deviceProfile)
        p.setProperty("proxyMode", s.proxyMode)
        putProxy(p, "proxy", s.proxy)
        p.setProperty("blockClipboard", s.blockClipboard.toString())
        p.setProperty("blockScreenshots", s.blockScreenshots.toString())
        p.setProperty("hideNetwork", s.hideNetwork.toString())
        p.setProperty("fakeLocation", s.fakeLocation.toString())
        p.setProperty("lat", s.lat.toString())
        p.setProperty("lon", s.lon.toString())
        p.setProperty("allow", s.allowedGroups.sorted().joinToString(","))
        val tmp = File(context.filesDir, "settings/$pkg.tmp")
        file(context, pkg) // make sure the folder exists
        tmp.outputStream().use { p.store(it, null) }
        if (!tmp.renameTo(file(context, pkg))) {
            file(context, pkg).writeText(tmp.readText())
            tmp.delete()
        }
    }

    /** The proxy this guest should use, or null for a direct connection. */
    fun effectiveProxy(context: Context, s: GuestSettings): ProxyConfig? {
        val cfg = when (s.proxyMode) {
            "off" -> null
            "custom" -> s.proxy
            else -> GlobalStore.load(context).proxy
        }
        return cfg?.takeIf { it.enabled }
    }
}
