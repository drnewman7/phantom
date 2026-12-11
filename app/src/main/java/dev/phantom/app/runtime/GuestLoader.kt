package dev.phantom.app.runtime

import android.content.Context
import android.content.pm.PackageManager
import dalvik.system.PathClassLoader

/** Loads a guest's code straight from its installed APK (read-only, so it is allowed on Android 14+). */
object GuestLoader {
    private val loaders = HashMap<String, ClassLoader>()

    @Synchronized
    fun classLoader(context: Context, guestPackage: String, parent: ClassLoader): ClassLoader =
        loaders.getOrPut(guestPackage) {
            val info = context.packageManager.getApplicationInfo(
                guestPackage,
                PackageManager.ApplicationInfoFlags.of(0),
            )
            PathClassLoader(info.sourceDir, parent)
        }
}
