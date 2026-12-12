package dev.phantom.app.runtime

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.io.File

/** Start, stop and wipe guests from the main process. */
object GuestControl {

    private fun pidFile(context: Context, slot: Int) = File(context.filesDir, "slot$slot.pid")

    /** Called by a guest process at start-up so the main process can stop it later. */
    fun recordPid(context: Context, slot: Int) {
        try {
            pidFile(context, slot).writeText(Process.myPid().toString())
        } catch (_: Exception) {
        }
    }

    /** Stops the guest's process if it is running. Returns true if something was stopped. */
    fun stop(context: Context, pkg: String): Boolean {
        val slot = SlotTable.slotOf(context, pkg) ?: return false
        val f = pidFile(context, slot)
        val pid = f.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: return false
        val cmdline = try {
            File("/proc/$pid/cmdline").readText().trim('\u0000')
        } catch (_: Exception) {
            return false
        }
        if (!cmdline.endsWith(":g$slot")) return false
        Process.killProcess(pid)
        PhantomLog.append(context, "stopped $pkg (slot $slot, pid $pid)")
        return true
    }

    /** Runs the guest. Returns an error message, or null if the launch was started. */
    fun launch(activity: Activity, pkg: String): String? {
        val spec = GuestResolver.resolve(activity, pkg) ?: return "Cannot read this app"
        val launcher = spec.launcherActivity ?: return "This app has no launcher screen"
        val slot = SlotTable.assign(activity, pkg)
            ?: return "All ${Guests.SLOTS} slots are used. Free one first."
        val settings = SettingsStore.load(activity, pkg)
        PhantomLog.append(
            activity,
            "launch $pkg in slot $slot (identity #${settings.generation + 1}, " +
                "androidId=${settings.androidIdMode} hideApps=${settings.hidePackages} spoof=${settings.spoofDevice})",
        )
        val intent = Intent().setClassName(activity.packageName, Guests.stubClassName(slot))
            .putExtra(Guests.EXTRA_GUEST_CLASS, launcher)
            // Each slot has its own task affinity, so every app opens in its own window in Recents.
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // A running guest keeps its old settings, so restart it first.
        val wasRunning = stop(activity, pkg)
        if (wasRunning) {
            Handler(Looper.getMainLooper()).postDelayed({ activity.startActivity(intent) }, 500)
        } else {
            activity.startActivity(intent)
        }
        return null
    }

    fun dataDir(context: Context, pkg: String) = File(context.filesDir, "phantom/guests/$pkg")

    fun dataSize(context: Context, pkg: String): Long = dataDir(context, pkg).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Deletes everything the guest saved inside PHANTOM. */
    fun clearData(context: Context, pkg: String) {
        stop(context, pkg)
        dataDir(context, pkg).deleteRecursively()
        File(context.dataDir, "shared_prefs").listFiles { f -> f.name.startsWith("phantom_${pkg}_") }
            ?.forEach { it.delete() }
        PhantomLog.append(context, "cleared data of $pkg")
    }

    /** Takes the app out of PHANTOM completely: stops it, wipes its data and settings, frees its slot. */
    fun remove(context: Context, pkg: String) {
        clearData(context, pkg)
        SlotTable.release(context, pkg)
        File(context.filesDir, "settings/$pkg.properties").delete()
        VirtualApps.remove(context, pkg)
        ImportedApps.remove(context, pkg)
        PhantomLog.append(context, "removed $pkg from PHANTOM")
    }
}
