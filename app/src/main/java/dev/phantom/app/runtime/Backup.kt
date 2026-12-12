package dev.phantom.app.runtime

import android.content.Context
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Saves and restores one app's data and PHANTOM settings as a zip file the user chooses. */
object Backup {
    private const val META = "phantom-backup.txt"

    fun export(context: Context, pkg: String, out: OutputStream) {
        GuestControl.stop(context, pkg)
        ZipOutputStream(out).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
            put(META, "package=$pkg\nversion=1\n".toByteArray())
            File(context.filesDir, "settings/$pkg.properties").takeIf { it.isFile }?.let { put("settings.properties", it.readBytes()) }
            val data = GuestControl.dataDir(context, pkg)
            data.walkTopDown().filter { it.isFile }.forEach { put("data/" + it.relativeTo(data).path, it.readBytes()) }
            File(context.dataDir, "shared_prefs").listFiles { f -> f.name.startsWith("phantom_${pkg}_") }
                ?.forEach { put("prefs/" + it.name, it.readBytes()) }
        }
    }

    /** Returns null on success or a readable error. */
    fun restore(context: Context, pkg: String, input: InputStream): String? {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (!e.isDirectory) entries[e.name] = zip.readBytes()
            }
        }
        val meta = entries[META]?.toString(Charsets.UTF_8) ?: return "This is not a PHANTOM backup"
        if (!meta.lines().contains("package=$pkg")) return "This backup is for a different app"
        GuestControl.clearData(context, pkg)
        val data = GuestControl.dataDir(context, pkg).apply { mkdirs() }
        val dataRoot = data.canonicalPath + File.separator
        entries["settings.properties"]?.let {
            File(context.filesDir, "settings").mkdirs()
            File(context.filesDir, "settings/$pkg.properties").writeBytes(it)
        }
        for ((name, bytes) in entries) {
            if (name.startsWith("data/")) {
                val f = File(data, name.removePrefix("data/"))
                if (!f.canonicalPath.startsWith(dataRoot)) continue // ignore paths that try to escape
                f.parentFile?.mkdirs()
                f.writeBytes(bytes)
            } else if (name.startsWith("prefs/")) {
                val n = name.removePrefix("prefs/")
                if (n.contains('/') || !n.startsWith("phantom_${pkg}_")) continue
                File(context.dataDir, "shared_prefs").apply { mkdirs() }
                File(context.dataDir, "shared_prefs/$n").writeBytes(bytes)
            }
        }
        return null
    }
}
