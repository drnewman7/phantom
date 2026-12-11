package dev.phantom.app.runtime

import android.content.Context
import java.io.File
import java.util.Properties

/** Per-guest privacy choices. Saved as a small file so guest processes can read it at start-up. */
class GuestSettings(
    var generation: Int = 0,
    var fakeAndroidId: Boolean = true,
    var hidePackages: Boolean = true,
    var spoofDevice: Boolean = false,
    var deviceProfile: String = "auto",
    val allowedGroups: MutableSet<String> = mutableSetOf(),
)

object SettingsStore {
    private fun file(context: Context, pkg: String): File {
        val dir = File(context.filesDir, "settings").apply { mkdirs() }
        return File(dir, "$pkg.properties")
    }

    @Synchronized
    fun load(context: Context, pkg: String): GuestSettings {
        val f = file(context, pkg)
        val s = GuestSettings()
        if (!f.exists()) return s
        try {
            val p = Properties().apply { f.inputStream().use { load(it) } }
            s.generation = p.getProperty("generation")?.toIntOrNull() ?: 0
            s.fakeAndroidId = p.getProperty("fakeAndroidId") != "false"
            s.hidePackages = p.getProperty("hidePackages") != "false"
            s.spoofDevice = p.getProperty("spoofDevice") == "true"
            s.deviceProfile = p.getProperty("deviceProfile") ?: "auto"
            p.getProperty("allow")?.split(",")?.filter { it.isNotBlank() }?.let { s.allowedGroups.addAll(it) }
        } catch (_: Exception) {
        }
        return s
    }

    @Synchronized
    fun save(context: Context, pkg: String, s: GuestSettings) {
        val p = Properties()
        p.setProperty("generation", s.generation.toString())
        p.setProperty("fakeAndroidId", s.fakeAndroidId.toString())
        p.setProperty("hidePackages", s.hidePackages.toString())
        p.setProperty("spoofDevice", s.spoofDevice.toString())
        p.setProperty("deviceProfile", s.deviceProfile)
        p.setProperty("allow", s.allowedGroups.sorted().joinToString(","))
        val tmp = File(context.filesDir, "settings/$pkg.tmp")
        file(context, pkg) // make sure the folder exists
        tmp.outputStream().use { p.store(it, null) }
        if (!tmp.renameTo(file(context, pkg))) {
            file(context, pkg).writeText(tmp.readText())
            tmp.delete()
        }
    }
}
