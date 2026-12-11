package dev.phantom.app

import android.app.Application
import android.content.Context
import dev.phantom.app.runtime.Guests
import dev.phantom.app.runtime.Hooks
import dev.phantom.app.runtime.IdentityStore
import dev.phantom.app.runtime.PhantomLog
import dev.phantom.app.runtime.SlotTable

/**
 * Runs in every process of the app. In a guest slot process (":g0".. ":g3") it installs the hooks
 * before any guest code can run.
 */
class PhantomApp : Application() {

    private fun slot(): Int? = Guests.slotOfProcess(Application.getProcessName())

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

        try {
            val fake = IdentityStore.fakeAndroidId(this, guest)
            PhantomLog.append(this, "android_id hook: " + Hooks.installAndroidIdHook(this, fake))
        } catch (t: Throwable) {
            PhantomLog.append(this, "android_id hook FAILED: $t")
        }
        try {
            PhantomLog.append(this, "package filter: " + Hooks.installPackageFilter(this, guest))
        } catch (t: Throwable) {
            PhantomLog.append(this, "package filter FAILED: $t")
        }
    }
}
