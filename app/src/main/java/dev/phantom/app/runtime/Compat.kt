package dev.phantom.app.runtime

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager

/** Plain-language report of what an app needs, and what PHANTOM can do for it. */
object Compat {
    private fun scan(pm: PackageManager, pkg: String, flag: Int): PackageInfo? =
        try {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flag.toLong()))
        } catch (_: Throwable) {
            null
        }

    fun report(context: Context, pkg: String): List<String> {
        val pm = context.packageManager
        val lines = mutableListOf<String>()
        val processes = HashSet<String>()

        val acts = scan(pm, pkg, PackageManager.GET_ACTIVITIES)?.activities
        val srv = scan(pm, pkg, PackageManager.GET_SERVICES)?.services
        val rcv = scan(pm, pkg, PackageManager.GET_RECEIVERS)?.receivers
        val prv = scan(pm, pkg, PackageManager.GET_PROVIDERS)?.providers
        acts?.forEach { processes.add(it.processName) }
        srv?.forEach { processes.add(it.processName) }
        rcv?.forEach { processes.add(it.processName) }
        prv?.forEach { processes.add(it.processName) }

        lines += "Screens: ${acts?.size ?: "?"} (supported)"
        lines += "Services: ${srv?.size ?: "?"} (run inside the app, start/stop/bind only)"
        lines += "Content providers: ${prv?.size ?: "?"} (started with the app)"
        lines += "Background receivers: ${rcv?.size ?: "?"} (not delivered; only live ones work)"
        lines += "Processes: ${if (processes.isEmpty()) "?" else processes.size.toString()} (all merged into one)"
        try {
            val ai = VirtualApps.info(context, pkg)?.applicationInfo ?: pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            lines += "Split APKs: ${ai.splitSourceDirs?.size ?: 0}"
            lines += "Custom Application class: ${ai.className ?: "none"}"
        } catch (_: Throwable) {
        }
        return lines
    }
}
