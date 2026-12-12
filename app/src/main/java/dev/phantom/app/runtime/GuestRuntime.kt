package dev.phantom.app.runtime

import android.app.Application
import android.content.ComponentName
import android.content.ContentProvider
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.Build
import dalvik.system.PathClassLoader
import java.io.File

/** One per guest process: the loaded guest code, resources, services and (lazily) its Application. */
class GuestRuntime(
    val host: Context,
    val spec: GuestSpec,
    val classLoader: ClassLoader,
    val resources: Resources,
    val settings: GuestSettings,
    val slot: Int,
) {
    val dataRoot: File = File(host.filesDir, "phantom/guests/${spec.packageName}").apply { mkdirs() }
    val services = ServiceHost(this)

    /** The guest's ApplicationInfo, but pointing its data folders at PHANTOM's private copy. */
    val guestAppInfo: ApplicationInfo = ApplicationInfo(spec.appInfo).apply {
        dataDir = dataRoot.path
        deviceProtectedDataDir = dataRoot.path
    }
    private val providers = mutableListOf<ContentProvider>()

    @Volatile
    var application: Application? = null

    /**
     * If [intent] points at one of the guest's own screens, returns a copy that opens it through
     * this slot's stub (so it stays inside PHANTOM). Otherwise null.
     */
    fun redirect(intent: Intent): Intent? {
        val cn = intent.component ?: return null
        if (cn.packageName != spec.packageName) return null
        return Intent(intent)
            .setComponent(ComponentName(host.packageName, Guests.stubClassName(slot)))
            .setPackage(null)
            .putExtra(Guests.EXTRA_GUEST_CLASS, cn.className)
    }

    /** Creates the guest's own Application once: providers first, then Application.onCreate. */
    @Synchronized
    fun ensureApplication(): Application {
        application?.let { return it }
        PhantomLog.append(host, "guest identity: " + Hooks.adoptGuestIdentity(spec.packageName, null))
        val app: Application = spec.appClassName
            ?.let { classLoader.loadClass(it).getDeclaredConstructor().newInstance() as Application }
            ?: Application()
        val attach = ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java)
        attach.isAccessible = true
        attach.invoke(app, GuestContext(host, this))
        application = app
        Hooks.adoptGuestIdentity(spec.packageName, app)
        PhantomLog.append(host, "guest Application created: ${app.javaClass.name}")
        installProviders()
        app.onCreate()
        PhantomLog.append(host, "guest Application.onCreate done")
        return app
    }

    private fun installProviders() {
        val infos = try {
            host.packageManager.getPackageInfo(
                spec.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PROVIDERS.toLong()),
            ).providers
        } catch (t: Throwable) {
            PhantomLog.append(host, "provider list failed: $t")
            null
        } ?: return
        var ok = 0
        for (info in infos) {
            if (!info.enabled) continue
            try {
                val p = classLoader.loadClass(info.name).getDeclaredConstructor().newInstance() as ContentProvider
                p.attachInfo(GuestContext(host, this), info)
                providers += p
                ok++
            } catch (t: Throwable) {
                PhantomLog.append(host, "provider ${info.name} failed: " + PhantomLog.describe(t).lines().take(2).joinToString(" | "))
            }
        }
        PhantomLog.append(host, "providers started: $ok of ${infos.size}")
    }

    companion object {
        @Volatile
        private var instance: GuestRuntime? = null

        @Synchronized
        fun get(host: Context): GuestRuntime? {
            instance?.let { return it }
            val slot = Guests.slotOfProcess(Guests.realProcess) ?: return null
            val pkg = SlotTable.guestOf(host, slot) ?: return null
            val spec = GuestResolver.resolve(host, pkg) ?: return null
            val hostLoader = host.classLoader
            val loader = createLoader(spec, hostLoader.parent ?: hostLoader)
            val resources = buildResources(host, spec)
            val settings = SettingsStore.load(host, pkg)
            return GuestRuntime(host, spec, loader, resources, settings, slot).also { instance = it }
        }

        /** Plain Resources over the guest's APKs; avoids vendor (e.g. MIUI) resource overrides. */
        private fun buildResources(host: Context, spec: GuestSpec): Resources {
            try {
                val am = android.content.res.AssetManager::class.java.getDeclaredConstructor().newInstance()
                val add = android.content.res.AssetManager::class.java.getDeclaredMethod("addAssetPath", String::class.java)
                var ok = true
                spec.sourceDirs.forEach { if ((add.invoke(am, it) as Int) == 0) ok = false }
                if (ok) {
                    val hr = host.resources
                    @Suppress("DEPRECATION")
                    return Resources(am, hr.displayMetrics, hr.configuration)
                }
                PhantomLog.append(host, "resources: addAssetPath failed, using system resources")
            } catch (t: Throwable) {
                PhantomLog.append(host, "resources: own assets FAILED(${t.javaClass.simpleName}), using system resources")
            }
            return host.packageManager.getResourcesForApplication(spec.appInfo)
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
