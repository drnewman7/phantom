package dev.phantom.app.runtime

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PersistableBundle

/**
 * Replaces the system's Instrumentation inside a guest process.
 * 1. newActivity: when Android wants a stub Activity, build the guest's Activity instead.
 * 2. callActivityOnCreate: before the guest's onCreate, give it the guest's resources and theme.
 * Everything else behaves like the normal Instrumentation.
 */
class PhantomInstrumentation(
    private val context: Context,
    private val base: Instrumentation,
) : Instrumentation() {

    override fun newActivity(cl: ClassLoader, className: String, intent: Intent?): Activity {
        if (className.startsWith(Guests.STUB_PREFIX) && intent != null) {
            val guestClass = intent.getStringExtra(Guests.EXTRA_GUEST_CLASS)
            val rt = GuestRuntime.get(context)
            if (guestClass != null && rt != null) {
                PhantomLog.append(context, "swapping $className for $guestClass (${rt.spec.packageName})")
                try {
                    try {
                        rt.ensureApplication()
                    } catch (t: Throwable) {
                        PhantomLog.append(context, "guest Application FAILED (continuing): " + PhantomLog.describe(t))
                    }
                    val activity = rt.classLoader.loadClass(guestClass)
                        .getDeclaredConstructor()
                        .newInstance() as Activity
                    PhantomLog.append(context, "guest activity created")
                    return activity
                } catch (t: Throwable) {
                    PhantomLog.append(context, "guest start FAILED: " + PhantomLog.describe(t))
                    // Fall through to the stub, which shows the error instead of crashing.
                }
            }
            PhantomLog.append(context, "swap skipped: guestClass=$guestClass runtime=${rt != null}")
        }
        return base.newActivity(cl, className, intent)
    }

    override fun callActivityOnCreate(activity: Activity, icicle: Bundle?) {
        prepare(activity)
        super.callActivityOnCreate(activity, icicle)
    }

    override fun callActivityOnCreate(activity: Activity, icicle: Bundle?, persistentState: PersistableBundle?) {
        prepare(activity)
        super.callActivityOnCreate(activity, icicle, persistentState)
    }

    private fun prepare(activity: Activity) {
        val rt = GuestRuntime.get(context) ?: return
        if (activity.javaClass.classLoader !== rt.classLoader) return
        PhantomLog.append(context, "context swap: " + Hooks.swapActivityContext(activity, rt))
    }
}
