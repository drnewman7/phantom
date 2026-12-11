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
                Bundle().apply { putString("value", fakeAndroidId) }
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

    /** Short list of a class's members, for the log when a guess about Android internals is wrong. */
    private fun describe(c: Class<*>): String {
        val fields = c.declaredFields.joinToString(",") { "${it.type.simpleName} ${it.name}" }
        val methods = c.declaredMethods.joinToString(",") {
            it.name + "(" + it.parameterTypes.joinToString("|") { p -> p.simpleName } + ")"
        }
        return "fields[$fields] methods[$methods]".take(1200)
    }
}
