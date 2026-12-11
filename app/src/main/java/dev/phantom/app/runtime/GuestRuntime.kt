package dev.phantom.app.runtime

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import dalvik.system.PathClassLoader
import android.os.Build
import java.io.File

/** One per guest process: the loaded guest code, resources and (lazily) its Application. */
class GuestRuntime(
    val host: Context,
    val spec: GuestSpec,
    val classLoader: ClassLoader,
    val resources: Resources,
) {
    val dataRoot: File = File(host.filesDir, "phantom/guests/${spec.packageName}").apply { mkdirs() }

    @Volatile
    var application: Application? = null

    /** Creates the guest's own Application object once and runs its onCreate. */
    @Synchronized
    fun ensureApplication(): Application {
        application?.let { return it }
        val app: Application = spec.appClassName
            ?.let { classLoader.loadClass(it).getDeclaredConstructor().newInstance() as Application }
            ?: Application()
        val attach = ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java)
        attach.isAccessible = true
        attach.invoke(app, GuestContext(host, this))
        application = app
        PhantomLog.append(host, "guest Application created: ${app.javaClass.name}")
        app.onCreate()
        PhantomLog.append(host, "guest Application.onCreate done")
        return app
    }

    companion object {
        @Volatile
        private var instance: GuestRuntime? = null

        @Synchronized
        fun get(host: Context): GuestRuntime? {
            instance?.let { return it }
            val slot = Guests.slotOfProcess(Application.getProcessName()) ?: return null
            val pkg = SlotTable.guestOf(host, slot) ?: return null
            val spec = GuestResolver.resolve(host, pkg) ?: return null
            val hostLoader = host.classLoader
            val loader = createLoader(spec, hostLoader.parent ?: hostLoader)
            val resources = host.packageManager.getResourcesForApplication(spec.appInfo)
            return GuestRuntime(host, spec, loader, resources).also { instance = it }
        }

        private fun createLoader(spec: GuestSpec, parent: ClassLoader): ClassLoader {
            val dex = spec.sourceDirs.joinToString(File.pathSeparator)
            val abi = Build.SUPPORTED_ABIS.firstOrNull()
            val libs = buildList {
                spec.nativeLibDir?.let { add(it) }
                if (abi != null) spec.sourceDirs.forEach { add("$it!/lib/$abi") }
            }.joinToString(File.pathSeparator)
            return PathClassLoader(dex, libs, parent)
        }
    }
}
