package dev.phantom.app

import android.app.Application
import android.content.Context
import dev.phantom.app.runtime.Guests
import dev.phantom.app.runtime.Hooks
import dev.phantom.app.runtime.IdentityStore
import dev.phantom.app.runtime.PhantomLog

/**
 * Runs in every process of the app. In the guest slot process (":g0") it installs the hooks
 * before any guest code can run.
 */
class PhantomApp : Application() {

    private fun isGuestProcess() = Application.getProcessName().endsWith(Guests.SLOT0_PROCESS_SUFFIX)

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (!isGuestProcess()) return
        try {
            PhantomLog.append(base, "guest process starting")
            PhantomLog.append(base, "instrumentation hook: " + Hooks.installInstrumentation(base))
        } catch (t: Throwable) {
            PhantomLog.append(base, "instrumentation hook FAILED: $t")
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (!isGuestProcess()) return

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            PhantomLog.append(this, "CRASH in ${thread.name}: ${error.stackTraceToString().take(1500)}")
            previous?.uncaughtException(thread, error)
        }

        try {
            val fake = IdentityStore.fakeAndroidId(this, Guests.SAMPLE_PACKAGE)
            PhantomLog.append(this, "android_id hook: " + Hooks.installAndroidIdHook(this, fake))
        } catch (t: Throwable) {
            PhantomLog.append(this, "android_id hook FAILED: $t")
        }
    }
}
