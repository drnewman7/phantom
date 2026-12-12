package dev.phantom.app.runtime

object Guests {
    const val SLOTS = 10
    const val STUB_PREFIX = "dev.phantom.app.runtime.StubActivity"

    const val EXTRA_GUEST_CLASS = "dev.phantom.extra.GUEST_CLASS"

    fun stubClassName(slot: Int) = STUB_PREFIX + slot

    /** Slot number from a process name like "dev.phantom.app:g2", or null for the main process. */
    fun slotOfProcess(processName: String): Int? =
        Regex(":g(\\d+)$").find(processName)?.groupValues?.get(1)?.toIntOrNull()
}
