package dev.phantom.app.identity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeIdentityTest {
    private val secret = ByteArray(32) { it.toByte() }

    @Test fun formatIs16LowerHex() {
        val id = FakeIdentity.androidId(secret, "com.example.app")
        assertTrue(id.matches(Regex("[0-9a-f]{16}")))
    }

    @Test fun stablePerGuest() {
        assertEquals(
            FakeIdentity.androidId(secret, "com.example.app"),
            FakeIdentity.androidId(secret, "com.example.app"),
        )
    }

    @Test fun differentGuestsDiffer() {
        assertNotEquals(
            FakeIdentity.androidId(secret, "com.example.a"),
            FakeIdentity.androidId(secret, "com.example.b"),
        )
    }

    @Test fun differentInstallsDiffer() {
        assertNotEquals(
            FakeIdentity.androidId(secret, "com.example.app"),
            FakeIdentity.androidId(ByteArray(32) { 7 }, "com.example.app"),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun shortSecretRejected() {
        FakeIdentity.androidId(ByteArray(4), "com.example.app")
    }

    @Test fun newGenerationGivesNewId() {
        val first = FakeIdentity.androidId(secret, FakeIdentity.guestKey("com.example.app", 0))
        val second = FakeIdentity.androidId(secret, FakeIdentity.guestKey("com.example.app", 1))
        assertNotEquals(first, second)
        assertEquals(first, FakeIdentity.androidId(secret, "com.example.app"))
    }
}
