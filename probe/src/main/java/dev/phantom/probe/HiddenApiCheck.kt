package dev.phantom.probe

/**
 * Tests whether Android internals that a virtualizer would need are reachable
 * by reflection from an ordinary app on this phone.
 *
 * Note: a hidden-API block and a removed member look the same from here
 * (both throw NoSuchXException), so "missing" means "blocked or gone".
 */
object HiddenApiCheck {

    private class Target(val cls: String, val kind: Char, val name: String, val why: String)

    private val targets = listOf(
        Target("android.app.ActivityThread", 'M', "currentActivityThread", "entry point to app internals"),
        Target("android.app.ActivityThread", 'F', "mInstrumentation", "swap in a hooked Instrumentation"),
        Target("android.app.ActivityThread", 'F', "mH", "intercept lifecycle messages"),
        Target("android.app.ActivityThread", 'F', "sPackageManager", "fake package list"),
        Target("android.app.ActivityThread", 'F', "mBoundApplication", "app bind data"),
        Target("android.app.Activity", 'M', "attach", "start a guest Activity"),
        Target("android.app.LoadedApk", 'F', "mClassLoader", "guest class loader"),
        Target("android.app.ContextImpl", 'F', "mPackageInfo", "context internals"),
        Target("android.app.ActivityManager", 'F', "IActivityManagerSingleton", "hook activity manager"),
        Target("android.app.ActivityTaskManager", 'F', "IActivityTaskManagerSingleton", "hook task manager"),
        Target("android.util.Singleton", 'F', "mInstance", "swap in proxied service"),
        Target("android.os.ServiceManager", 'M', "getService", "get system services"),
        Target("android.os.ServiceManager", 'F', "sCache", "swap service binders"),
        Target("android.provider.Settings\$NameValueCache", 'F', "mProviderHolder", "fake Settings reads"),
        Target("android.content.ContentResolver", 'M', "acquireProvider", "content provider access"),
    )

    fun run(): String {
        val sb = StringBuilder()
        var ok = 0
        for (t in targets) {
            val result = try {
                val c = Class.forName(t.cls)
                when (t.kind) {
                    'F' -> { c.getDeclaredField(t.name); "ok" }
                    else -> {
                        if (c.declaredMethods.any { it.name == t.name }) "ok" else "missing (blocked or gone)"
                    }
                }
            } catch (e: ClassNotFoundException) {
                "class not found"
            } catch (e: NoSuchFieldException) {
                "missing (blocked or gone)"
            } catch (e: Throwable) {
                "error (${e.javaClass.simpleName})"
            }
            if (result == "ok") ok++
            sb.append(t.cls.substringAfterLast('.')).append('.').append(t.name)
                .append(": ").append(result).append('\n')
        }
        sb.append("\nreachable: ").append(ok).append(" of ").append(targets.size).append('\n')
        return sb.toString()
    }
}
