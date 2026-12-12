package dev.phantom.app.runtime

import android.content.Context
import java.io.File

/** Phone apps the user chose to bring into PHANTOM (the real app stays installed and untouched). */
object ImportedApps {
    private fun file(c: Context) = File(c.filesDir, "imported.txt")

    fun list(c: Context): Set<String> =
        if (file(c).isFile) file(c).readLines().map { it.trim() }.filter { it.isNotEmpty() }.toSet() else emptySet()

    fun add(c: Context, pkg: String) = file(c).writeText((list(c) + pkg).joinToString("\n"))

    fun remove(c: Context, pkg: String) = file(c).writeText((list(c) - pkg).joinToString("\n"))
}
