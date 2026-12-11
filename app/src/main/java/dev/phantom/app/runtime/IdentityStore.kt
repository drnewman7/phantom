package dev.phantom.app.runtime

import android.content.Context
import dev.phantom.app.identity.FakeIdentity
import java.io.File
import java.security.SecureRandom

/** Keeps the per-install secret that fake identifiers are derived from. */
object IdentityStore {

    @Synchronized
    fun installSecret(context: Context): ByteArray {
        val f = File(context.filesDir, "identity.key")
        if (f.exists() && f.length() >= 32) return f.readBytes()
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val tmp = File(context.filesDir, "identity.key.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(f)) {
            tmp.delete()
            if (f.exists() && f.length() >= 32) return f.readBytes()
            f.writeBytes(bytes)
        }
        return bytes
    }

    fun fakeAndroidId(context: Context, guestPackage: String, generation: Int): String =
        FakeIdentity.androidId(installSecret(context), FakeIdentity.guestKey(guestPackage, generation))
}
