package dev.phantom.app.identity

import java.security.MessageDigest

/**
 * Generates a stable, fake ANDROID_ID per guest.
 *
 * The value is derived from a per-install secret plus the guest package name, so:
 * - the same guest always sees the same fake id (apps expect it to be stable),
 * - different guests see different ids (they cannot be linked to each other),
 * - none of it relates to the real device id.
 *
 * It is a simulated identifier, not a real one.
 */
object FakeIdentity {

    fun androidId(installSecret: ByteArray, guestPackage: String): String {
        require(installSecret.size >= 16) { "install secret too short" }
        val md = MessageDigest.getInstance("SHA-256")
        md.update(installSecret)
        md.update(0)
        md.update("android_id".toByteArray(Charsets.UTF_8))
        md.update(0)
        md.update(guestPackage.toByteArray(Charsets.UTF_8))
        val digest = md.digest()
        // ANDROID_ID is 64 bits shown as 16 lowercase hex chars.
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    /** Key that, with the install secret, decides a guest's identity. Generation 0 is the first identity. */
    fun guestKey(guestPackage: String, generation: Int): String =
        if (generation == 0) guestPackage else "$guestPackage#$generation"
}
