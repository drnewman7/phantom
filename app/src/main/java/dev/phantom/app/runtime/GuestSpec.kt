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
                launcherActivity = pm.getLaunchIntentForPackage(pkg)?.component?.className,
            )
        } catch (e: Exception) {
            PhantomLog.append(context, "resolve($pkg) failed: $e")
            null
        }
}
