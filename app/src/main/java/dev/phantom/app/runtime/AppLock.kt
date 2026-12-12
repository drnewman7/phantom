package dev.phantom.app.runtime

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.util.Base64
import dev.phantom.app.LockActivity
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PIN (and optional fingerprint) lock for the PHANTOM screens. Only the salted PIN hash is stored. */
object AppLock {
    private const val RELOCK_MS = 60_000L

    @Volatile
    private var unlockedAt = 0L

    private fun prefs(c: Context) = c.getSharedPreferences("lock_state", Context.MODE_PRIVATE)

    fun enabled(c: Context) = prefs(c).getString("hash", null) != null
    fun fingerprintEnabled(c: Context) = prefs(c).getBoolean("bio", false)
    fun setFingerprint(c: Context, on: Boolean) = prefs(c).edit().putBoolean("bio", on).apply()

    private fun hash(pin: String, salt: ByteArray): String {
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256))
        return Base64.encodeToString(key.encoded, Base64.NO_WRAP)
    }

    fun setPin(c: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(c).edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("hash", hash(pin, salt)).apply()
        markUnlocked()
    }

    fun check(c: Context, pin: String): Boolean {
        val p = prefs(c)
        val salt = Base64.decode(p.getString("salt", null) ?: return false, Base64.NO_WRAP)
        return hash(pin, salt) == p.getString("hash", null)
    }

    fun clear(c: Context) = prefs(c).edit().clear().apply()

    fun markUnlocked() { unlockedAt = System.currentTimeMillis() }

    fun needsUnlock(c: Context) = enabled(c) && System.currentTimeMillis() - unlockedAt > RELOCK_MS

    /** Call from onResume of a screen. Returns true if the screen must stay hidden. */
    fun gate(activity: Activity): Boolean {
        if (!needsUnlock(activity)) return false
        activity.startActivity(Intent(activity, LockActivity::class.java))
        return true
    }
}
