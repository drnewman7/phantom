package dev.phantom.app.runtime

import android.content.Context
import java.io.File

/**
 * Remembers which guest app lives in which slot (process). Written only by the main process,
 * read by the guest processes at start-up so they know who they are.
 */
object SlotTable {
    private fun file(context: Context) = File(context.filesDir, "slots.txt")

    private fun load(context: Context): MutableMap<Int, String> {
        val map = sortedMapOf<Int, String>()
        val f = file(context)
        if (!f.exists()) return map
        f.readLines().forEach { line ->
            val i = line.indexOf('=')
            if (i > 0) line.substring(0, i).toIntOrNull()?.let { map[it] = line.substring(i + 1) }
        }
        return map
    }

    @Synchronized
    fun guestOf(context: Context, slot: Int): String? = load(context)[slot]

    @Synchronized
    fun slotOf(context: Context, pkg: String): Int? =
        load(context).entries.firstOrNull { it.value == pkg }?.key

    /** Returns the guest's slot, giving it a free one if it has none. Null if all slots are taken. */
    @Synchronized
    fun assign(context: Context, pkg: String): Int? {
        val map = load(context)
        map.entries.firstOrNull { it.value == pkg }?.let { return it.key }
        val free = (0 until Guests.SLOTS).firstOrNull { it !in map } ?: return null
        map[free] = pkg
        val tmp = File(context.filesDir, "slots.tmp")
        tmp.writeText(map.entries.joinToString("\n") { "${it.key}=${it.value}" })
        if (!tmp.renameTo(file(context))) file(context).writeText(tmp.readText())
        return free
    }

    @Synchronized
    fun release(context: Context, pkg: String) {
        val map = load(context)
        if (map.values.removeAll { it == pkg }) {
            file(context).writeText(map.entries.joinToString("\n") { "${it.key}=${it.value}" })
        }
    }

    @Synchronized
    fun all(context: Context): Map<Int, String> = load(context)
}
