package dev.phantom.app.runtime

import android.app.Application
import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Tiny shared log file so we can see what happened inside the guest process without a PC. */
object PhantomLog {
    private const val MAX_BYTES = 64 * 1024L

    private fun file(context: Context) = File(context.filesDir, "phantom.log")

    fun append(context: Context, message: String) {
        try {
            val f = file(context)
            if (f.exists() && f.length() > MAX_BYTES) f.delete()
            val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            val line = "$time [${Application.getProcessName()}] $message\n"
            FileOutputStream(f, true).use { it.write(line.toByteArray()) }
        } catch (_: Exception) {
            // Logging must never crash the app.
        }
    }

    fun read(context: Context): String =
        try {
            val f = file(context)
            if (f.exists()) f.readText() else "(log is empty)"
        } catch (e: Exception) {
            "(cannot read log: ${e.javaClass.simpleName})"
        }

    fun clear(context: Context) {
        try {
            file(context).delete()
        } catch (_: Exception) {
        }
    }
}
