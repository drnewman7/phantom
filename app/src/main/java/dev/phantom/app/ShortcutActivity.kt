package dev.phantom.app

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import dev.phantom.app.runtime.AppLock
import dev.phantom.app.runtime.GuestControl

/** Target of home-screen shortcuts: unlocks if needed, then starts the app inside PHANTOM. */
class ShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        if (AppLock.gate(this)) return
        val pkg = intent.getStringExtra("pkg")
        if (pkg != null) {
            val err = GuestControl.launch(this, pkg)
            if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
