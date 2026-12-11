package dev.phantom.app.runtime

/** Spike constants. Phase 3 supports exactly one hard-coded sample guest. */
object Guests {
    const val SAMPLE_PACKAGE = "dev.phantom.guest"
    const val SAMPLE_ACTIVITY = "dev.phantom.guest.GuestActivity"

    const val EXTRA_GUEST_PACKAGE = "dev.phantom.extra.GUEST_PACKAGE"
    const val EXTRA_GUEST_CLASS = "dev.phantom.extra.GUEST_CLASS"

    /** Process suffix declared in the manifest for the first stub slot. */
    const val SLOT0_PROCESS_SUFFIX = ":g0"
}
