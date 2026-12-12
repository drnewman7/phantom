package dev.phantom.app

import android.app.Application
import android.content.Context
import dev.phantom.app.runtime.DeviceProfiles
import dev.phantom.app.runtime.GuestControl
import dev.phantom.app.runtime.Guests
import dev.phantom.app.runtime.SettingsStore
import dev.phantom.app.runtime.Hooks
import dev.phantom.app.runtime.IdentityStore
import dev.phantom.app.runtime.PhantomLog
import dev.phantom.app.runtime.ProxyHook
import dev.phantom.app.runtime.SlotTable

/**
 * Runs in every process of the app. In a guest slot process (":g0".. ":g3") it installs the hooks
 * before any guest code can run.
 */
class PhantomApp : Application() {

    private fun slot(): Int? = Guests.slotOfProcess(Guests.realProcess)

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (slot() == null) return
        try {
            PhantomLog.append(base, "guest process starting")
            PhantomLog.append(base, "instrumentation hook: " + Hooks.installInstrumentation(base))
        } catch (t: Throwable) {
            PhantomLog.append(base, "instrumentation hook FAILED: $t")
        }
    }

    override fun onCreate() {
        super.onCreate()
        val slot = slot() ?: return

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            PhantomLog.append(this, "CRASH in ${thread.name}: ${error.stackTraceToString().take(1800)}")
            previous?.uncaughtException(thread, error)
        }

        val guest = SlotTable.guestOf(this, slot)
        if (guest == null) {
            PhantomLog.append(this, "slot $slot has no guest assigned")
            return
        }
        PhantomLog.append(this, "slot $slot runs $guest")
        GuestControl.recordPid(this, slot)
        Hooks.installCrashGuard(this)

        val settings = SettingsStore.load(this, guest)
        if (settings.androidIdMode != "real") {
            try {
                val value = if (settings.androidIdMode == "hidden") null
                else IdentityStore.fakeAndroidId(this, guest, settings.generation)
                PhantomLog.append(this, "android_id (${settings.androidIdMode}): " + Hooks.installAndroidIdHook(this, value))
            } catch (t: Throwable) {
                PhantomLog.append(this, "android_id hook FAILED: $t")
            }
        }
        try {
            val blocked = Hooks.blockedAuthorities(settings)
            if (blocked.isNotEmpty()) PhantomLog.append(this, "provider guard: " + Hooks.installProviderGuard(blocked))
        } catch (t: Throwable) {
            PhantomLog.append(this, "provider guard FAILED: $t")
        }
        try {
            val proxy = SettingsStore.effectiveProxy(this, settings)
            if (proxy != null) PhantomLog.append(this, "proxy: " + ProxyHook.install(proxy))
            else PhantomLog.append(this, "proxy: direct connection")
        } catch (t: Throwable) {
            PhantomLog.append(this, "proxy FAILED: $t")
        }
        val virtualInfo = if (dev.phantom.app.runtime.VirtualApps.has(this, guest)) dev.phantom.app.runtime.VirtualApps.info(this, guest) else null
        if (settings.hidePackages || virtualInfo != null) {
            try {
                PhantomLog.append(this, "package filter: " + Hooks.installPackageFilter(this, guest, settings.hidePackages, virtualInfo))
            } catch (t: Throwable) {
                PhantomLog.append(this, "package filter FAILED: $t")
            }
        }
        val profile = DeviceProfiles.resolve(settings, (guest + settings.generation).hashCode())
        if (profile != null) {
            try {
                PhantomLog.append(this, "device profile: " + Hooks.installBuildSpoof(profile))
            } catch (t: Throwable) {
                PhantomLog.append(this, "device profile FAILED: $t")
            }
        }
    }
}
