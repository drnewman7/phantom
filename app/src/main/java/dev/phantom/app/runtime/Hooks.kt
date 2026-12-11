@file:SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi")

package dev.phantom.app.runtime

import android.annotation.SuppressLint
import android.app.Instrumentation
import android.content.Context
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
    fun installAndroidIdHook(context: Context, fakeAndroidId: String): String {
        val secureClass = Class.forName("android.provider.Settings\$Secure")
        val cache = secureClass.getDeclaredField("sNameValueCache").apply { isAccessible = true }.get(null)
            ?: return "FAILED: sNameValueCache is null"
        val holder = cache.javaClass.getDeclaredField("mProviderHolder").apply { isAccessible = true }.get(cache)
            ?: return "FAILED: mProviderHolder is null"

        // Make the holder acquire the real provider first, so we have something to forward to.
        holder.javaClass.getDeclaredMethod("getProvider", android.content.ContentResolver::class.java)
            .apply { isAccessible = true }
            .invoke(holder, context.contentResolver)

        val providerField = holder.javaClass.getDeclaredField("mContentProvider").apply { isAccessible = true }
        val original = providerField.get(holder) ?: return "FAILED: mContentProvider is null"
        if (Proxy.isProxyClass(original.javaClass)) return "already installed"

        val iface = Class.forName("android.content.IContentProvider")
        val handler = InvocationHandler { _, method, args ->
            val a = args ?: emptyArray<Any?>()
            if (method.name == "call" &&
                a.any { it == "GET_secure" } &&
                a.any { it == "android_id" }
            ) {
                Bundle().apply { putString("value", fakeAndroidId) }
            } else {
                try {
                    method.invoke(original, *a)
                } catch (e: InvocationTargetException) {
                    throw e.targetException
                }
            }
        }
        val proxy = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface), handler)
        providerField.set(holder, proxy)
        return "ok"
    }
}
