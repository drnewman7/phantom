package dev.phantom.app

import android.app.Activity
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import dev.phantom.app.runtime.AppLock

class LockActivity : Activity() {
    private lateinit var pin: EditText
    private var fails = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE)
        pin = EditText(this).apply {
            hint = "PIN"
            setHintTextColor(Ui.MUTED)
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            textSize = 24f
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            background = Ui.glass(context, 18)
            setPadding(Ui.dp(context, 18), Ui.dp(context, 14), Ui.dp(context, 18), Ui.dp(context, 14))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(Ui.text(context, "PHANTOM is locked", 24f, Ui.TEXT, bold = true))
            addView(Ui.gap(context, 18))
            addView(Ui.fullWidth(context, pin, 0))
            addView(Ui.fullWidth(context, Ui.button(context, "Unlock", primary = true) { tryPin() }, 12))
            if (AppLock.fingerprintEnabled(context)) {
                addView(Ui.fullWidth(context, Ui.button(context, "Use fingerprint") { askFingerprint() }, 8))
            }
        }
        setContentView(Ui.screen(this, col))
        onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { finishAffinity() }
        if (AppLock.fingerprintEnabled(this)) askFingerprint()
    }

    private fun tryPin() {
        if (AppLock.check(this, pin.text.toString())) {
            done()
        } else {
            fails++
            pin.setText("")
            Toast.makeText(this, "Wrong PIN" + if (fails >= 5) " (wait a moment)" else "", Toast.LENGTH_SHORT).show()
            if (fails >= 5) {
                pin.isEnabled = false
                pin.postDelayed({ pin.isEnabled = true; fails = 0 }, 10_000)
            }
        }
    }

    private fun askFingerprint() {
        try {
            val prompt = BiometricPrompt.Builder(this)
                .setTitle("Unlock PHANTOM")
                .setNegativeButton("Use PIN", mainExecutor) { _, _ -> }
                .build()
            prompt.authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = done()
            })
        } catch (_: Throwable) {
        }
    }

    private fun done() {
        AppLock.markUnlocked()
        finish()
    }
}
