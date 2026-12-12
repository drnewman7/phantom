package dev.phantom.app.runtime

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

/** Everything PHANTOM needs to know about one installed app that it will run as a guest. */
class GuestSpec(
    val packageName: String,
    val label: String,
    val appInfo: ApplicationInfo,
    val sourceDirs: List<String>,
    val nativeLibDir: String?,
    val appClassName: String?,
    val launcherActivity: String?,
)

object GuestResolver {
    fun resolve(context: Context, pkg: String): GuestSpec? =
        try {
            val pm = context.packageManager
            val ai = pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            GuestSpec(
                packageName = pkg,
                label = pm.getApplicationLabel(ai).toString(),
                appInfo = ai,
                sourceDirs = listOf(ai.sourceDir) + (ai.splitSourceDirs?.toList() ?: emptyList()),
                nativeLibDir = ai.nativeLibraryDir,
                appClassName = ai.className,
                launcherActivity = realLauncher(pm, pkg),
            )
        } catch (e: Exception) {
            PhantomLog.append(context, "resolve($pkg) failed: $e")
            null
        }

    /** Launcher components are often <activity-alias> entries; the class to load is the alias's target. */
    private fun realLauncher(pm: PackageManager, pkg: String): String? {
        val cn = pm.getLaunchIntentForPackage(pkg)?.component ?: return null
        return try {
            val info = pm.getActivityInfo(cn, PackageManager.ComponentInfoFlags.of(0))
            info.targetActivity ?: cn.className
        } catch (_: Throwable) {
            cn.className
        }
    }
}
