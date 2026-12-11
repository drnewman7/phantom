package dev.phantom.app.runtime

/**
 * Simulated device descriptions that a guest can be shown instead of your real phone.
 * They are made-up combinations for privacy, not genuine device records.
 */
class DeviceProfile(
    val id: String,
    val name: String,
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val product: String,
    val board: String,
    val fingerprint: String,
)

object DeviceProfiles {
    val all = listOf(
        DeviceProfile("pixel8", "Pixel 8", "Google", "google", "Pixel 8", "shiba", "shiba", "shiba",
            "google/shiba/shiba:16/BP2A.250605.031/12345678:user/release-keys"),
        DeviceProfile("pixel7", "Pixel 7", "Google", "google", "Pixel 7", "panther", "panther", "panther",
            "google/panther/panther:16/BP2A.250605.031/12345678:user/release-keys"),
        DeviceProfile("galaxys23", "Galaxy S23", "samsung", "samsung", "SM-S911B", "dm1q", "dm1qxx", "kalama",
            "samsung/dm1qxx/dm1q:16/BP2A.250605.031/S911BXXU1AWA1:user/release-keys"),
        DeviceProfile("oneplus11", "OnePlus 11", "OnePlus", "OnePlus", "CPH2449", "OP594DL1", "CPH2449", "kalama",
            "OnePlus/CPH2449/OP594DL1:16/BP2A.250605.031/T.1234567:user/release-keys"),
        DeviceProfile("xiaomi13", "Xiaomi 13", "Xiaomi", "Xiaomi", "2211133G", "fuxi", "fuxi", "kalama",
            "Xiaomi/fuxi/fuxi:16/BP2A.250605.031/OS2.0.1.0:user/release-keys"),
    )

    fun byId(id: String): DeviceProfile? = all.firstOrNull { it.id == id }

    /** The profile this guest should see, or null to show the real device. */
    fun resolve(settings: GuestSettings, seed: Int): DeviceProfile? {
        if (!settings.spoofDevice) return null
        if (settings.deviceProfile == "auto") return all[Math.floorMod(seed, all.size)]
        return byId(settings.deviceProfile)
    }
}
