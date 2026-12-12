package dev.phantom.app.runtime

import android.content.pm.PackageManager

class PermGroup(
    val id: String,
    val title: String,
    val desc: String,
    /** Permissions PHANTOM itself declares for this group (the real Android grant). */
    val perms: List<String>,
    /** Other names for the same thing that guests may ask about. */
    val aliases: List<String> = emptyList(),
)

/**
 * Virtual permission manager. All guests share PHANTOM's Android permissions, so PHANTOM adds its
 * own per-app layer on top: a blocked permission is reported as denied to that guest.
 * This is a policy layer inside PHANTOM, not an operating-system boundary.
 */
object PermissionGroups {
    private const val P = "android.permission."

    val all = listOf(
        PermGroup("camera", "Camera", "Take photos and video.", listOf(P + "CAMERA")),
        PermGroup("mic", "Microphone", "Record audio.", listOf(P + "RECORD_AUDIO")),
        PermGroup("location", "Location", "See where you are.", listOf(P + "ACCESS_FINE_LOCATION", P + "ACCESS_COARSE_LOCATION")),
        PermGroup("contacts", "Contacts", "Read and edit your contacts.", listOf(P + "READ_CONTACTS", P + "WRITE_CONTACTS")),
        PermGroup("calendar", "Calendar", "Read and edit calendar events.", listOf(P + "READ_CALENDAR", P + "WRITE_CALENDAR")),
        PermGroup(
            "photos", "Photos and videos", "Read pictures and videos on this phone.",
            listOf(P + "READ_MEDIA_IMAGES", P + "READ_MEDIA_VIDEO", P + "READ_MEDIA_VISUAL_USER_SELECTED"),
            listOf(P + "READ_EXTERNAL_STORAGE"),
        ),
        PermGroup("audio", "Music and audio", "Read audio files on this phone.", listOf(P + "READ_MEDIA_AUDIO")),
        PermGroup("notifications", "Notifications", "Show notifications.", listOf(P + "POST_NOTIFICATIONS")),
        PermGroup(
            "nearby", "Nearby devices", "Find and connect to Bluetooth and Wi-Fi devices.",
            listOf(P + "BLUETOOTH_CONNECT", P + "BLUETOOTH_SCAN", P + "NEARBY_WIFI_DEVICES"),
        ),
    )

    /** Never offered, always reported as denied inside PHANTOM. */
    val alwaysBlocked = setOf(
        P + "READ_PHONE_STATE", P + "READ_PHONE_NUMBERS", P + "READ_SMS", P + "RECEIVE_SMS", P + "SEND_SMS",
        P + "READ_CALL_LOG", P + "WRITE_CALL_LOG", P + "CALL_PHONE", P + "ANSWER_PHONE_CALLS",
        P + "PROCESS_OUTGOING_CALLS", P + "GET_ACCOUNTS", P + "BODY_SENSORS", P + "ACTIVITY_RECOGNITION",
        P + "READ_PRIVILEGED_PHONE_STATE",
    )

    fun groupOf(permission: String): PermGroup? =
        all.firstOrNull { permission in it.perms || permission in it.aliases }

    /** True if this guest must be told "denied" for [permission]. */
    fun isDenied(settings: GuestSettings, permission: String): Boolean {
        if (permission in alwaysBlocked) return true
        val group = groupOf(permission) ?: return false
        if (group.id == "location" && settings.fakeLocation) return false
        return group.id !in settings.allowedGroups
    }

    fun deniedResult() = PackageManager.PERMISSION_DENIED
}
