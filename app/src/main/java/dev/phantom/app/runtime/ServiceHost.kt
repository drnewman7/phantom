package dev.phantom.app.runtime

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Runs the guest's Services inside the guest process, because Android would otherwise start the
 * real installed app's service outside PHANTOM. Only start/stop/bind are supported.
 */
class ServiceHost(private val rt: GuestRuntime) {
    private val main = Handler(Looper.getMainLooper())
    private val services = HashMap<String, Service>()
    private val bound = HashMap<ServiceConnection, ComponentName>()
    private var startId = 0

    /** The guest component this intent points at, or null if it is not one of ours. */
    fun target(intent: Intent): ComponentName? {
        val cn = intent.component
        if (cn != null) return if (cn.packageName == rt.spec.packageName) cn else null
        if (intent.`package` != rt.spec.packageName) return null
        val info = rt.host.packageManager
            .resolveService(intent, PackageManager.ResolveInfoFlags.of(0))?.serviceInfo ?: return null
        return ComponentName(info.packageName, info.name)
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    private fun log(msg: String) = PhantomLog.append(rt.host, "service: $msg")

    private fun getOrCreate(cn: ComponentName): Service {
        services[cn.className]?.let { return it }
        val s = rt.classLoader.loadClass(cn.className).getDeclaredConstructor().newInstance() as Service
        val attach = ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java)
        attach.isAccessible = true
        attach.invoke(s, GuestContext(rt.host, rt))
        try {
            Service::class.java.getDeclaredField("mApplication").apply { isAccessible = true }.set(s, rt.application)
        } catch (_: Throwable) {
        }
        services[cn.className] = s
        s.onCreate()
        log("created ${cn.shortClassName}")
        return s
    }

    fun start(intent: Intent): ComponentName? {
        val cn = target(intent) ?: return null
        onMain {
            try {
                getOrCreate(cn).onStartCommand(intent, 0, ++startId)
            } catch (t: Throwable) {
                log("start ${cn.shortClassName} failed: " + PhantomLog.describe(t).lines().take(3).joinToString(" | "))
            }
        }
        return cn
    }

    fun stop(intent: Intent): Boolean {
        val cn = target(intent) ?: return false
        onMain {
            try {
                services.remove(cn.className)?.onDestroy()
            } catch (t: Throwable) {
                log("stop ${cn.shortClassName} failed: $t")
            }
        }
        return true
    }

    fun bind(intent: Intent, conn: ServiceConnection): Boolean {
        val cn = target(intent) ?: return false
        onMain {
            try {
                val binder: IBinder? = getOrCreate(cn).onBind(intent)
                bound[conn] = cn
                if (binder != null) conn.onServiceConnected(cn, binder) else conn.onNullBinding(cn)
            } catch (t: Throwable) {
                log("bind ${cn.shortClassName} failed: " + PhantomLog.describe(t).lines().take(3).joinToString(" | "))
            }
        }
        return true
    }

    fun unbind(conn: ServiceConnection): Boolean {
        val cn = bound.remove(conn) ?: return false
        onMain {
            try {
                services[cn.className]?.onUnbind(Intent().setComponent(cn))
                conn.onServiceDisconnected(cn)
            } catch (_: Throwable) {
            }
        }
        return true
    }
}
