package dev.phantom.app.runtime

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.content.pm.PackageManager
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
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
            val rt = GuestRuntime.get(context)
            // Extras may hold the guest's own classes; they must be read with the guest's class loader.
            if (rt != null) intent.setExtrasClassLoader(rt.classLoader)
            val guestClass = intent.getStringExtra(Guests.EXTRA_GUEST_CLASS)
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
        GuestRuntime.get(context)?.let { icicle?.classLoader = it.classLoader }
        super.callActivityOnCreate(activity, icicle)
    }

    override fun callActivityOnCreate(activity: Activity, icicle: Bundle?, persistentState: PersistableBundle?) {
        prepare(activity)
        GuestRuntime.get(context)?.let { icicle?.classLoader = it.classLoader }
        super.callActivityOnCreate(activity, icicle, persistentState)
    }

    private fun prepare(activity: Activity) {
        val rt = GuestRuntime.get(context) ?: return
        if (activity.javaClass.classLoader !== rt.classLoader) return
        activity.intent?.setExtrasClassLoader(rt.classLoader)
        if (rt.settings.blockScreenshots) {
            activity.window.setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
            )
        }
        PhantomLog.append(context, "context swap: " + Hooks.swapActivityContext(activity, rt))
    }

    // ---- Screen navigation inside the guest ----
    // Activity.startActivityForResult calls these (hidden) methods by name, so defining them here
    // lets PHANTOM redirect the guest's own screens to its stub, and answer permission prompts.

    private val execForActivity: Method? by lazy {
        findExec(Activity::class.java)
    }
    private val execForString: Method? by lazy {
        findExec(String::class.java)
    }

    private fun findExec(targetType: Class<*>): Method? =
        try {
            Instrumentation::class.java.getDeclaredMethod(
                "execStartActivity",
                Context::class.java, IBinder::class.java, IBinder::class.java,
                targetType, Intent::class.java, Int::class.javaPrimitiveType!!, Bundle::class.java,
            ).apply { isAccessible = true }
        } catch (t: Throwable) {
            PhantomLog.append(context, "execStartActivity(${targetType.simpleName}) not reachable: $t")
            null
        }

    private fun rewrite(intent: Intent): Intent = GuestRuntime.get(context)?.redirect(intent) ?: intent

    private fun callBase(m: Method?, vararg args: Any?): Instrumentation.ActivityResult? {
        val method = m ?: throw IllegalStateException("execStartActivity is not reachable on this Android version")
        try {
            return method.invoke(base, *args) as Instrumentation.ActivityResult?
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }

    fun execStartActivity(
        who: Context, contextThread: IBinder, token: IBinder, target: Activity?,
        intent: Intent, requestCode: Int, options: Bundle?,
    ): Instrumentation.ActivityResult? =
        callBase(execForActivity, who, contextThread, token, target, rewrite(intent), requestCode, options)

    fun execStartActivity(
        who: Context, contextThread: IBinder, token: IBinder, target: String?,
        intent: Intent, requestCode: Int, options: Bundle?,
    ): Instrumentation.ActivityResult? {
        // Permission prompts: answer "denied" ourselves when this guest is not allowed the permission.
        if (intent.action == "android.content.pm.action.REQUEST_PERMISSIONS") {
            val rt = GuestRuntime.get(context)
            val names = intent.getStringArrayExtra("android.content.pm.extra.REQUEST_PERMISSIONS_NAMES")
            val activity = who as? Activity
            if (rt != null && names != null && activity != null) {
                val fakeGrant = rt.settings.fakeLocation &&
                    names.all { PermissionGroups.groupOf(it)?.id == "location" }
                if (fakeGrant || names.all { PermissionGroups.isDenied(rt.settings, it) }) {
                    val result = if (fakeGrant) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
                    PhantomLog.append(context, "permission request answered by PHANTOM (${if (fakeGrant) "fake location" else "denied"}): ${names.joinToString()}")
                    Handler(Looper.getMainLooper()).post {
                        activity.onRequestPermissionsResult(requestCode, names, IntArray(names.size) { result })
                    }
                    return null
                }
            }
        }
        return callBase(execForString, who, contextThread, token, target, rewrite(intent), requestCode, options)
    }
}
