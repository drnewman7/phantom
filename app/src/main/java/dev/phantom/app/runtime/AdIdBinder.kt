package dev.phantom.app.runtime

import android.os.Binder
import android.os.Parcel

/**
 * Stands in for Google's advertising-ID service. It answers like a user who opted out of ad
 * tracking: an all-zero ID and "limit ad tracking" switched on. Apps then see no usable ID.
 */
class AdIdBinder : Binder() {
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        when (code) {
            1 -> {
                data.enforceInterface(DESCRIPTOR)
                reply?.writeNoException()
                reply?.writeString("00000000-0000-0000-0000-000000000000")
                return true
            }
            2 -> {
                data.enforceInterface(DESCRIPTOR)
                reply?.writeNoException()
                reply?.writeInt(1)
                return true
            }
        }
        return super.onTransact(code, data, reply, flags)
    }

    companion object {
        const val DESCRIPTOR = "com.google.android.gms.ads.identifier.internal.IAdvertisingIdService"
        const val ACTION = "com.google.android.gms.ads.identifier.service.START"
    }
}
