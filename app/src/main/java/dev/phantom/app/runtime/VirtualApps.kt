package dev.phantom.app.runtime

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import java.io.File
import java.util.Properties
import java.util.zip.ZipFile

/**
 * Apps installed straight into PHANTOM from an APK file. They are NOT installed in Android:
 * the files live in PHANTOM's private folder and are loaded from there.
 */
object VirtualApps {
    private const val NS = "http://schemas.android.com/apk/res/android"
    private const val FLAGS = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
        PackageManager.GET_PROVIDERS or PackageManager.GET_RECEIVERS or PackageManager.GET_META_DATA or
        PackageManager.GET_PERMISSIONS

    fun root(context: Context) = File(context.filesDir, "phantom/apps").apply { mkdirs() }
    fun dir(context: Context, pkg: String) = File(root(context), pkg)
    fun has(context: Context, pkg: String) = File(dir(context, pkg), "base.apk").isFile

    fun list(context: Context): List<String> =
        root(context).listFiles { f -> f.isDirectory && File(f, "base.apk").isFile }?.map { it.name }.orEmpty()

    fun apks(context: Context, pkg: String): List<File> {
        val d = dir(context, pkg)
        val base = File(d, "base.apk")
        val splits = d.listFiles { f -> f.name.startsWith("split_") && f.name.endsWith(".apk") }
            ?.sortedBy { it.name }.orEmpty()
        return listOf(base) + splits
    }

    /** PackageInfo of the stored APK, with paths filled in the way an installed app's would be. */
    fun info(context: Context, pkg: String): PackageInfo? {
        val files = apks(context, pkg)
        if (!files[0].isFile) return null
        val pm = context.packageManager
        val pi = pm.getPackageArchiveInfo(files[0].path, PackageManager.PackageInfoFlags.of(FLAGS.toLong() or PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
            ?: return null
        val ai = pi.applicationInfo ?: return null
        ai.sourceDir = files[0].path
        ai.publicSourceDir = files[0].path
        ai.splitSourceDirs = files.drop(1).map { it.path }.toTypedArray().takeIf { it.isNotEmpty() }
        ai.splitPublicSourceDirs = ai.splitSourceDirs
        ai.nativeLibraryDir = File(dir(context, pkg), "lib").path
        ai.uid = context.applicationInfo.uid
        ai.dataDir = File(context.filesDir, "phantom/guests/$pkg").path
        ai.flags = ai.flags or ApplicationInfo.FLAG_INSTALLED
        listOfNotNull(pi.activities, pi.services, pi.receivers, pi.providers).forEach { arr ->
            arr.forEach { it.applicationInfo = ai }
        }
        return pi
    }

    fun label(context: Context, pkg: String): String? =
        meta(context, pkg).getProperty("label")

    fun launcher(context: Context, pkg: String): String? =
        meta(context, pkg).getProperty("launcher")

    fun icon(context: Context, pkg: String): Drawable? = try {
        info(context, pkg)?.applicationInfo?.loadIcon(context.packageManager)
    } catch (_: Throwable) {
        null
    }

    private fun meta(context: Context, pkg: String): Properties = Properties().apply {
        val f = File(dir(context, pkg), "meta.properties")
        if (f.isFile) f.inputStream().use { load(it) }
    }

    fun remove(context: Context, pkg: String) {
        dir(context, pkg).deleteRecursively()
    }

    /** Installs from a file the user picked. Returns the package name, or throws with a readable message. */
    fun install(context: Context, uri: Uri): String {
        val work = File(context.cacheDir, "install").apply { deleteRecursively(); mkdirs() }
        val picked = File(work, "picked")
        context.contentResolver.openInputStream(uri)?.use { i -> picked.outputStream().use { o -> i.copyTo(o) } }
            ?: error("Cannot read that file")
        val apkFiles = mutableListOf<File>()
        ZipFile(picked).use { zip ->
            if (zip.getEntry("AndroidManifest.xml") != null) {
                apkFiles += File(work, "base.apk").also { picked.copyTo(it, true) }
            } else {
                // A bundle (.apks / .xapk / .apkm): take every .apk inside.
                val entries = zip.entries().asSequence().filter { !it.isDirectory && it.name.endsWith(".apk") }.toList()
                if (entries.isEmpty()) error("This file has no APK inside")
                entries.forEach { e ->
                    val out = File(work, "e_" + e.name.substringAfterLast('/'))
                    zip.getInputStream(e).use { i -> out.outputStream().use { o -> i.copyTo(o) } }
                    apkFiles += out
                }
            }
        }
        // Pick the base APK: the one that declares a launcher or is not a config split.
        val pm = context.packageManager
        fun pkgOf(f: File) = pm.getPackageArchiveInfo(f.path, 0)
        val base = apkFiles.firstOrNull { f ->
            val p = pkgOf(f)
            p != null && !f.name.contains("config.") && !f.name.contains("split_config")
        } ?: apkFiles[0]
        val pi = pkgOf(base) ?: error("Android cannot read this APK (is it complete?)")
        val pkg = pi.packageName
        if (pkg == context.packageName) error("That is PHANTOM itself")
        val target = dir(context, pkg)
        GuestControl.stop(context, pkg)
        target.deleteRecursively()
        target.mkdirs()
        base.copyTo(File(target, "base.apk"), true)
        var n = 0
        apkFiles.filter { it != base }.forEach { it.copyTo(File(target, "split_${n++}.apk"), true) }
        extractLibs(apks(context, pkg), File(target, "lib"))
        val full = info(context, pkg) ?: error("Could not read the stored APK")
        val label = full.applicationInfo?.loadLabel(pm)?.toString() ?: pkg
        val launcher = findLauncher(context, pkg)
        Properties().apply {
            setProperty("label", label)
            if (launcher != null) setProperty("launcher", launcher)
            File(target, "meta.properties").outputStream().use { store(it, null) }
        }
        work.deleteRecursively()
        PhantomLog.append(context, "installed $pkg into PHANTOM ($label), launcher=$launcher, splits=$n")
        return pkg
    }

    private fun extractLibs(files: List<File>, out: File) {
        out.mkdirs()
        // First ABI (in the phone's preference order) that any of the APKs provides.
        val abis = Build.SUPPORTED_ABIS.toList()
        val have = HashSet<String>()
        files.forEach { f ->
            ZipFile(f).use { z -> z.entries().asSequence().forEach { e ->
                if (e.name.startsWith("lib/") && e.name.endsWith(".so")) have += e.name.split('/')[1]
            } }
        }
        val abi = abis.firstOrNull { it in have } ?: return
        files.forEach { f ->
            ZipFile(f).use { z -> z.entries().asSequence().forEach { e ->
                if (e.name.startsWith("lib/$abi/") && e.name.endsWith(".so")) {
                    File(out, e.name.substringAfterLast('/')).outputStream().use { o -> z.getInputStream(e).use { it.copyTo(o) } }
                }
            } }
        }
    }

    /** Reads the binary manifest to find the activity with the MAIN + LAUNCHER filter. */
    private fun findLauncher(context: Context, pkg: String): String? {
        val pi = info(context, pkg) ?: return null
        val ai = pi.applicationInfo ?: return null
        val res = context.packageManager.getResourcesForApplication(ai)
        res.assets.openXmlResourceParser("AndroidManifest.xml").use { p ->
            var inItem = false
            var name: String? = null
            var target: String? = null
            var main = false
            var launcher = false
            var ev = p.eventType
            fun full(n: String?) = when {
                n == null -> null
                n.startsWith(".") -> pkg + n
                !n.contains('.') -> "$pkg.$n"
                else -> n
            }
            while (ev != android.content.res.XmlResourceParser.END_DOCUMENT) {
                if (ev == android.content.res.XmlResourceParser.START_TAG) {
                    when (p.name) {
                        "activity", "activity-alias" -> {
                            inItem = true
                            name = p.getAttributeValue(NS, "name")
                            target = p.getAttributeValue(NS, "targetActivity")
                            main = false
                            launcher = false
                        }
                        "action" -> if (inItem && p.getAttributeValue(NS, "name") == "android.intent.action.MAIN") main = true
                        "category" -> if (inItem && p.getAttributeValue(NS, "name") == "android.intent.category.LAUNCHER") launcher = true
                    }
                } else if (ev == android.content.res.XmlResourceParser.END_TAG && (p.name == "activity" || p.name == "activity-alias")) {
                    if (inItem && main && launcher) return full(target ?: name)
                    inItem = false
                }
                ev = p.next()
            }
        }
        return null
    }
}
