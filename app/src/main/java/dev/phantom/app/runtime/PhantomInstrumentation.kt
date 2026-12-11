package dev.phantom.app.runtime

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent

/**
 * Replaces the system's Instrumentation inside a guest process.
 * Only one job: when Android wants to create the stub Activity, build the guest's Activity instead.
 * Everything else behaves like the normal Instrumentation.
 */
class PhantomInstrumentation(
    private val context: Context,
    private val base: Instrumentation,
) : Instrumentation() {

    override fun newActivity(cl: ClassLoader, className: String, intent: Intent?): Activity {
        if (className == StubActivity0::class.java.name && intent != null) {
            val guestPackage = intent.getStringExtra(Guests.EXTRA_GUEST_PACKAGE)
            val guestClass = intent.getStringExtra(Guests.EXTRA_GUEST_CLASS)
            if (guestPackage != null && guestClass != null) {
                PhantomLog.append(context, "swapping stub for $guestClass")
                val guestLoader = GuestLoader.classLoader(context, guestPackage, cl)
                val activity = guestLoader.loadClass(guestClass)
                    .getDeclaredConstructor()
                    .newInstance() as Activity
                PhantomLog.append(context, "guest activity created")
                return activity
            }
        }
        return base.newActivity(cl, className, intent)
    }
}
