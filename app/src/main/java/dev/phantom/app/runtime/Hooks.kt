@file:SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi")

package dev.phantom.app.runtime

import android.annotation.SuppressLint
import android.app.Instrumentation
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.res.Resources
import android.content.ComponentName
import android.content.pm.PackageManager
import android.view.ContextThemeWrapper
import android.os.Bundle
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * Deliberate use of hidden Android internals. Phase 3 spike.
 * These are a policy layer inside one process, not a security boundary.
 * Probe showed these members are reachable on Android 16; they may break on other versions.
 */
object Hooks {

    /** Swap ActivityThread.mInstrumentation for ours. Returns a status line. */
    fun installInstrumentation(context: Context): String {
        val atClass = Class.forName("android.app.ActivityThread")
        val thread = atClass.getDeclaredMethod("currentActivityThread").apply { isAccessible = true }.invoke(null)
            ?: return "FAILED: currentActivityThread() returned null"
        val field = atClass.getDeclaredField("mInstrumentation").apply { isAccessible = true }
        val current = field.get(thread) as? Instrumentation
            ?: return "FAILED: mInstrumentation is null"
        if (current is PhantomInstrumentation) return "already installed"
        field.set(thread, PhantomInstrumentation(context, current))
        return "ok"
    }

    /**
     * Make Settings.Secure.ANDROID_ID return [fakeAndroidId] in this process.
     * Works by wrapping the content provider that Settings uses with a proxy that answers
     * the one "GET_secure android_id" call itself and forwards everything else.
     */
    fun installAndroidIdHook(context: Context, fakeAndroidId: String?): String {
        val secureClass = Class.forName("android.provider.Settings\$Secure")
        val cache = secureClass.getDeclaredField("sNameValueCache").apply { isAccessible = true }.get(null)
            ?: return "FAILED: sNameValueCache is null"
        val holder = cache.javaClass.getDeclaredField("mProviderHolder").apply { isAccessible = true }.get(cache)
            ?: return "FAILED: mProviderHolder is null"

        val iface = Class.forName("android.content.IContentProvider")
        val holderClass = holder.javaClass

        // Find the field that holds the provider by its type, not by a guessed name.
        val providerField = holderClass.declaredFields.firstOrNull { it.type == iface }
            ?.apply { isAccessible = true }
            ?: return "FAILED: no IContentProvider field in ${holderClass.name}; ${describe(holderClass)}"

        // If Settings has not fetched its provider yet, get the same one ourselves.
        var original = providerField.get(holder)
        if (original == null) {
            val acquire = android.content.ContentResolver::class.java.declaredMethods.firstOrNull {
                it.name == "acquireProvider" && it.parameterTypes.contentEquals(arrayOf(String::class.java))
            } ?: return "FAILED: no acquireProvider(String); ${describe(android.content.ContentResolver::class.java)}"
            acquire.isAccessible = true
            original = acquire.invoke(context.contentResolver, "settings")
        }
        val target: Any = original ?: return "FAILED: could not get settings provider"
        if (Proxy.isProxyClass(target.javaClass)) return "already installed"

        val handler = InvocationHandler { _, method, args ->
            val a = args ?: emptyArray<Any?>()
            if (method.name == "call" &&
                a.any { it == "GET_secure" } &&
                a.any { it == "android_id" }
            ) {
                Bundle().apply { if (fakeAndroidId != null) putString("value", fakeAndroidId) }
            } else {
                try {
                    method.invoke(target, *a)
                } catch (e: InvocationTargetException) {
                    throw e.targetException
                }
            }
        }
        val proxy = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface), handler)
        providerField.set(holder, proxy)
        return "ok"
    }

    /**
     * Refuses to hand the guest process certain content providers (return "not found"). Used to hide
     * Google's device ID and to enforce the permission manager for contacts, calendar and media.
     */
    fun installProviderGuard(blocked: Set<String>, guestPackage: String, hostPackage: String): String {
        val amClass = Class.forName("android.app.ActivityManager")
        val singleton = amClass.getDeclaredField("IActivityManagerSingleton").apply { isAccessible = true }.get(null)
            ?: return "FAILED: singleton is null"
        val instanceField = Class.forName("android.util.Singleton").getDeclaredField("mInstance")
            .apply { isAccessible = true }
        val current = instanceField.get(singleton)
            ?: amClass.getDeclaredMethod("getService").apply { isAccessible = true }.invoke(null)
            ?: return "FAILED: IActivityManager is null"
        if (Proxy.isProxyClass(current.javaClass)) return "already installed"
        val iface = Class.forName("android.app.IActivityManager")
        val handler = InvocationHandler { _, method, args ->
            val a = args ?: emptyArray<Any?>()
            if (method.name == "getContentProvider" && a.any { it is String && it in blocked }) {
                null
            } else {
                // Android checks that "who is calling" belongs to this process's UID. Guests give their
                // own package name (not ours), so present PHANTOM's name to the system instead.
                for (i in a.indices) if (a[i] == guestPackage) (a as Array<Any?>)[i] = hostPackage
                try {
                    method.invoke(current, *a)
                } catch (e: InvocationTargetException) {
                    throw e.targetException
                }
            }
        }
        instanceField.set(singleton, Proxy.newProxyInstance(iface.classLoader, arrayOf(iface), handler))
        return "ok (${blocked.size} authorities)"
    }

    /** Authorities this guest must not reach, given its settings. */
    fun blockedAuthorities(s: GuestSettings): Set<String> = buildSet {
        if (s.blockGsf) add("com.google.android.gsf.gservices")
        if ("contacts" !in s.allowedGroups) addAll(listOf("com.android.contacts", "contacts"))
        if ("calendar" !in s.allowedGroups) addAll(listOf("com.android.calendar", "calendar"))
        if ("photos" !in s.allowedGroups && "audio" !in s.allowedGroups) add("media")
    }

    /** Show the guest process a different device model. Only the Java-visible Build fields change. */
    fun installBuildSpoof(profile: DeviceProfile): String {
        val buildClass = Class.forName("android.os.Build")
        val values = mapOf(
            "MANUFACTURER" to profile.manufacturer,
            "BRAND" to profile.brand,
            "MODEL" to profile.model,
            "DEVICE" to profile.device,
            "PRODUCT" to profile.product,
            "BOARD" to profile.board,
            "FINGERPRINT" to profile.fingerprint,
        )
        val failed = mutableListOf<String>()
        for ((name, value) in values) {
            try {
                buildClass.getDeclaredField(name).apply { isAccessible = true }.set(null, value)
            } catch (t: Throwable) {
                failed += name
            }
        }
        return if (failed.isEmpty()) "ok (${profile.name})" else "partial, failed: $failed"
    }

    /** Short list of a class's members, for the log when a guess about Android internals is wrong. */
    private fun describe(c: Class<*>): String {
        val fields = c.declaredFields.joinToString(",") { "${it.type.simpleName} ${it.name}" }
        val methods = c.declaredMethods.joinToString(",") {
            it.name + "(" + it.parameterTypes.joinToString("|") { p -> p.simpleName } + ")"
        }
        return "fields[$fields] methods[$methods]".take(1200)
    }

    /**
     * Give a freshly created guest Activity the guest's context: its own package name, resources,
     * theme and data folder. Each step is tried on its own so the log shows exactly what worked.
     */
    fun swapActivityContext(activity: Activity, rt: GuestRuntime): String {
        val steps = StringBuilder()
        fun step(name: String, block: () -> Unit) {
            try {
                block()
                steps.append(name).append("=ok ")
            } catch (t: Throwable) {
                steps.append(name).append("=FAILED(").append(t.javaClass.simpleName).append(") ")
            }
        }
        step("base") {
            val f = ContextWrapper::class.java.getDeclaredField("mBase").apply { isAccessible = true }
            f.set(activity, GuestContext(f.get(activity) as Context, rt))
        }
        step("resources") {
            ContextThemeWrapper::class.java.getDeclaredField("mResources")
                .apply { isAccessible = true }.set(activity, rt.resources)
        }
        var themeNote = "?"
        val themeRes = try {
            val info = rt.host.packageManager.getActivityInfo(
                ComponentName(rt.spec.packageName, activity.javaClass.name),
                PackageManager.ComponentInfoFlags.of(0),
            )
            val t = if (info.theme != 0) info.theme else rt.spec.appInfo.theme
            if (t != 0) t else android.R.style.Theme_DeviceDefault_Light
        } catch (_: Throwable) {
            android.R.style.Theme_DeviceDefault_Light
        }
        step("inflater") {
            ContextThemeWrapper::class.java.getDeclaredField("mInflater")
                .apply { isAccessible = true }.set(activity, null)
        }
        step("themeId") {
            // setTheme(Theme) is the one reachable way to install a Theme built from the guest's resources.
            val guestTheme = rt.resources.newTheme().apply { applyStyle(themeRes, true) }
            val m = ContextThemeWrapper::class.java.getDeclaredMethod("setTheme", Resources.Theme::class.java)
            m.isAccessible = true
            m.invoke(activity, guestTheme)
        }
        step("themeName") {
            val n = rt.resources.getResourceName(themeRes)
            themeNote = n
        }
        step("application") {
            Activity::class.java.getDeclaredField("mApplication")
                .apply { isAccessible = true }.set(activity, rt.ensureApplication())
        }
        val result = steps.toString().trim() + " theme=" + themeNote
        return if (result.contains("FAILED")) {
            result + " | ContextThemeWrapper " + describe(ContextThemeWrapper::class.java)
        } else {
            result
        }
    }

    /**
     * Make the package list that the guest process sees contain only system apps and the guest
     * itself. Works by wrapping the system package service that every PackageManager in this
     * process talks to.
     */
    fun installPackageFilter(
        context: Context,
        guestPackage: String,
        filter: Boolean = true,
        virtual: PackageInfo? = null,
    ): String {
        val atClass = Class.forName("android.app.ActivityThread")
        val iface = Class.forName("android.content.pm.IPackageManager")
        val field = atClass.getDeclaredField("sPackageManager").apply { isAccessible = true }
        var original = field.get(null)
        if (original == null) {
            atClass.getDeclaredMethod("getPackageManager").apply { isAccessible = true }.invoke(null)
            original = field.get(null)
        }
        val target: Any = original ?: return "FAILED: sPackageManager is null"
        if (Proxy.isProxyClass(target.javaClass)) return "already installed"

        fun allowed(item: Any?): Boolean {
            val info: ApplicationInfo? = when (item) {
                is PackageInfo -> item.applicationInfo
                is ApplicationInfo -> item
                else -> null
            }
            val pkg = (item as? PackageInfo)?.packageName ?: info?.packageName ?: return true
            if (pkg == guestPackage) return true
            val system = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
            return info != null && (info.flags and system) != 0
        }

        val handler = InvocationHandler { _, method, args ->
            val a = args ?: emptyArray<Any?>()
            run {
                val first = a.firstOrNull()
                when (method.name) {
                    "getPackageInfo" -> if (virtual != null && first == guestPackage) return@InvocationHandler virtual
                    "getApplicationInfo" -> if (virtual != null && first == guestPackage) return@InvocationHandler virtual.applicationInfo
                    "getPackageUid" -> if (virtual != null && first == guestPackage) return@InvocationHandler virtual.applicationInfo?.uid
                    // Guests may not change component state of a package that is not really theirs.
                    "setComponentEnabledSetting", "setComponentEnabledSettings", "setApplicationEnabledSetting" ->
                        return@InvocationHandler null
                    "getActivityInfo", "getServiceInfo", "getReceiverInfo", "getProviderInfo" -> {
                        val cn = first as? ComponentName
                        if (virtual != null && cn != null && cn.packageName == guestPackage) {
                            val all = listOfNotNull(virtual.activities, virtual.services, virtual.receivers, virtual.providers)
                                .flatMap { it.asList() }
                            all.firstOrNull { it.name == cn.className && it.javaClass.simpleName.let { n ->
                                when (method.name) {
                                    "getActivityInfo", "getReceiverInfo" -> n == "ActivityInfo"
                                    "getServiceInfo" -> n == "ServiceInfo"
                                    else -> n == "ProviderInfo"
                                }
                            } }?.let { return@InvocationHandler it }
                        }
                    }
                }
            }
            val result = try {
                method.invoke(target, *a)
            } catch (e: InvocationTargetException) {
                throw e.targetException
            }
            if (filter && result != null &&
                (method.name == "getInstalledPackages" || method.name == "getInstalledApplications")
            ) {
                val list = result.javaClass.getMethod("getList").invoke(result) as List<*>
                result.javaClass.getConstructor(List::class.java).newInstance(list.filter { allowed(it) })
            } else {
                result
            }
        }
        val proxy = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface), handler)
        field.set(null, proxy)
        return "ok"
    }

    private val widgetDone = java.util.Collections.newSetFromMap(java.util.WeakHashMap<Any, Boolean>())

    /** Replaces the AppWidgetManager's service binder by one that answers "nothing here" to every call. */
    fun neuterAppWidgets(manager: Any) {
        synchronized(widgetDone) { if (!widgetDone.add(manager)) return }
        try {
            val f = manager.javaClass.getDeclaredField("mService").apply { isAccessible = true }
            val iface = Class.forName("com.android.internal.appwidget.IAppWidgetService")
            val proxy = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface)) { _, m, _ ->
                when (m.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    java.lang.Float.TYPE -> 0f
                    java.lang.Void.TYPE -> null
                    IntArray::class.java -> IntArray(0)
                    else -> null
                }
            }
            f.set(manager, proxy)
        } catch (_: Throwable) {
        }
    }

    /** Makes the process look like the guest's own: process name, and the "current application". */
    fun adoptGuestIdentity(pkg: String, app: android.app.Application?): String {
        val out = StringBuilder()
        try {
            val at = Class.forName("android.app.ActivityThread")
            val thread = at.getDeclaredMethod("currentActivityThread").apply { isAccessible = true }.invoke(null)
            if (app == null) {
                val bound = at.getDeclaredField("mBoundApplication").apply { isAccessible = true }.get(thread)
                bound.javaClass.getDeclaredField("processName").apply { isAccessible = true }.set(bound, pkg)
                out.append("processName=ok ")
            } else {
                at.getDeclaredField("mInitialApplication").apply { isAccessible = true }.set(thread, app)
                out.append("currentApplication=ok ")
            }
        } catch (t: Throwable) {
            out.append(if (app == null) "processName" else "currentApplication").append("=FAILED(${t.javaClass.simpleName}) ")
        }
        return out.toString().trim()
    }

    /**
     * Some guest SDKs (Google's measurement library, for one) make calls Android refuses for a package
     * that does not own this UID. Those errors surface on the main thread; keep the guest alive instead
     * of dying from them. Anything else still crashes normally.
     */
    fun installCrashGuard(context: Context) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            while (true) {
                try {
                    android.os.Looper.loop()
                    break
                } catch (t: Throwable) {
                    val text = t.stackTraceToString()
                    if (text.contains("Unknown calling package") || text.contains("com.google.android.gms")) {
                        PhantomLog.append(context, "ignored a Google Play services error: " + t.toString().take(160))
                    } else {
                        throw t
                    }
                }
            }
        }
    }

    // ---- Service wrappers: clipboard, Wi-Fi details, location ----

    private fun swapService(
        manager: Any,
        tag: String,
        field: String,
        ifaceName: String,
        handler: (target: Any, method: java.lang.reflect.Method, args: Array<Any?>) -> Any?,
    ) {
        try {
            val f = manager.javaClass.getDeclaredField(field).apply { isAccessible = true }
            val orig = f.get(manager) ?: return
            if (Proxy.isProxyClass(orig.javaClass)) return
            val iface = Class.forName(ifaceName)
            f.set(manager, Proxy.newProxyInstance(iface.classLoader, arrayOf(iface)) { _, m, a ->
                handler(orig, m, a ?: emptyArray())
            })
        } catch (_: Throwable) {
        }
    }

    private fun pass(target: Any, m: java.lang.reflect.Method, a: Array<Any?>): Any? =
        try {
            m.invoke(target, *a)
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }

    /** Guests can still copy, but cannot read what is on the clipboard. (This also stops pasting.) */
    fun guardClipboard(manager: Any) {
        swapService(manager, "clip", "mService", "android.content.IClipboard") { t, m, a ->
            when (m.name) {
                "getPrimaryClip", "getPrimaryClipDescription" -> null
                "hasPrimaryClip", "hasClipboardText" -> false
                "addPrimaryClipChangedListener", "removePrimaryClipChangedListener" -> null
                else -> pass(t, m, a)
            }
        }
    }

    /** Wi-Fi name, MAC and scan results come back empty. */
    fun hideWifi(manager: Any) {
        swapService(manager, "wifi", "mService", "android.net.wifi.IWifiManager") { t, m, a ->
            when (m.name) {
                "getConnectionInfo" -> Class.forName("android.net.wifi.WifiInfo").getDeclaredConstructor().newInstance()
                "getScanResults", "getConfiguredNetworks", "getPrivilegedConfiguredNetworks" -> {
                    val rt = m.returnType
                    if (rt.simpleName == "ParceledListSlice") rt.getConstructor(List::class.java).newInstance(emptyList<Any>())
                    else emptyList<Any>()
                }
                else -> pass(t, m, a)
            }
        }
    }

    private fun implementsNamed(o: Any?, simple: String): Boolean {
        var c: Class<*>? = o?.javaClass
        while (c != null) {
            if (c.name.endsWith(".$simple") || c.interfaces.any { it.name.endsWith(".$simple") }) return true
            c = c.superclass
        }
        return false
    }

    private val fakeListeners = java.util.concurrent.CopyOnWriteArrayList<Any>()
    private var fakeThread: android.os.Handler? = null

    /** The guest sees [lat],[lon] and never reaches the real location service. */
    fun fakeLocation(manager: Any, lat: Double, lon: Double) {
        fun makeLoc(): android.location.Location = android.location.Location("gps").apply {
            val rnd = java.util.Random()
            latitude = lat + (rnd.nextDouble() - 0.5) * 0.00006
            longitude = lon + (rnd.nextDouble() - 0.5) * 0.00006
            accuracy = 10f + rnd.nextFloat() * 8f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos()
        }
        val noop: Any? = try {
            val cb = Class.forName("android.os.IRemoteCallback")
            Proxy.newProxyInstance(cb.classLoader, arrayOf(cb)) { _, _, _ -> null }
        } catch (_: Throwable) {
            null
        }
        fun deliver(listener: Any) {
            try {
                val m = listener.javaClass.methods.first { it.name == "onLocationChanged" && it.parameterTypes.isNotEmpty() }
                val loc = makeLoc()
                val args = m.parameterTypes.mapIndexed { i, type ->
                    when {
                        i == 0 && List::class.java.isAssignableFrom(type) -> listOf(loc)
                        i == 0 -> loc
                        else -> noop
                    }
                }
                m.invoke(listener, *args.toTypedArray())
            } catch (_: Throwable) {
            }
        }
        swapService(manager, "loc", "mService", "android.location.ILocationManager") { t, m, a ->
            when (m.name) {
                "getLastLocation" -> makeLoc()
                "registerLocationListener" -> {
                    val l = a.firstOrNull { implementsNamed(it, "ILocationListener") }
                    if (l != null) {
                        fakeListeners.add(l)
                        val h = fakeThread ?: android.os.Handler(
                            android.os.HandlerThread("phantom-fakeloc").apply { start() }.looper,
                        ).also { fakeThread = it }
                        h.post(object : Runnable {
                            override fun run() {
                                if (l !in fakeListeners) return
                                deliver(l)
                                h.postDelayed(this, 1000)
                            }
                        })
                    }
                    null
                }
                "unregisterLocationListener" -> {
                    a.firstOrNull { implementsNamed(it, "ILocationListener") }?.let { fakeListeners.remove(it) }
                    null
                }
                "getCurrentLocation" -> {
                    val cb = a.firstOrNull { implementsNamed(it, "ILocationCallback") }
                    try {
                        cb?.javaClass?.methods?.first { it.name == "onLocation" }?.invoke(cb, makeLoc())
                    } catch (_: Throwable) {
                    }
                    null
                }
                "isProviderEnabledForUser", "isLocationEnabledForUser", "hasProvider" -> true
                else -> pass(t, m, a)
            }
        }
    }
}
