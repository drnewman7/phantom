package dev.phantom.app

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Shared building blocks so every screen has the same glass look. */
object Ui {
    const val BG = 0xFF07090E.toInt()
    const val CARD = 0x26FFFFFF
    const val CARD_HI = 0x3AFFFFFF
    const val TEXT = 0xFFF2F4F8.toInt()
    const val MUTED = 0xFFA9B0BF.toInt()
    const val ACCENT = 0xFF9B82FF.toInt()
    const val GOOD = 0xFF5BE3A0.toInt()
    const val DANGER = 0xFFFF7B7B.toInt()

    fun dp(context: Context, v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    fun glass(context: Context, radiusDp: Int = 20, strength: Float = 1f) =
        GlassDrawable(dp(context, radiusDp).toFloat(), strength)

    fun rounded(context: Context, color: Int, radiusDp: Int = 16) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(context, radiusDp).toFloat()
    }

    fun text(context: Context, s: String, sp: Float = 14f, color: Int = TEXT, bold: Boolean = false, mono: Boolean = false) =
        TextView(context).apply {
            text = s
            textSize = sp
            setTextColor(color)
            if (mono) typeface = Typeface.MONOSPACE
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    fun button(context: Context, label: String, primary: Boolean = false, danger: Boolean = false, onClick: () -> Unit) =
        Button(context).apply {
            text = label
            isAllCaps = false
            stateListAnimator = null
            textSize = 15f
            setTextColor(if (danger) DANGER else TEXT)
            background = if (primary) {
                GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFF8F6BFF.toInt(), 0xFF3F8CFF.toInt())).apply {
                    cornerRadius = dp(context, 16).toFloat()
                    setStroke(dp(context, 1), 0x66FFFFFF)
                }
            } else {
                glass(context, 16)
            }
            setPadding(dp(context, 16), dp(context, 13), dp(context, 16), dp(context, 13))
            setOnClickListener { onClick() }
            Motion.pressable(this)
        }

    fun card(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = glass(context, 22)
        val p = dp(context, 18)
        setPadding(p, p, p, p)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(context, 14) }
    }

    fun gap(context: Context, dpHeight: Int) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(context, dpHeight))
    }

    fun fullWidth(context: Context, view: View, topDp: Int = 0): View = view.apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(context, topDp) }
    }

    /** Puts [content] over the animated glass backdrop and keeps it clear of the system bars. */
    fun screen(context: Context, content: View): FrameLayout {
        applyInsets(content)
        return FrameLayout(context).apply {
            addView(GlassBackground(context), FrameLayout.LayoutParams(-1, -1))
            addView(content, FrameLayout.LayoutParams(-1, -1))
        }
    }

    fun applyInsets(view: View, extraDp: Int = 16) {
        view.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            val pad = dp(v.context, extraDp)
            v.setPadding(bars.left + pad, bars.top + pad, bars.right + pad, bars.bottom + pad)
            insets
        }
    }

    fun input(context: Context, hint: String, value: String = "", password: Boolean = false, number: Boolean = false) =
        android.widget.EditText(context).apply {
            this.hint = hint
            setText(value)
            setHintTextColor(MUTED)
            setTextColor(TEXT)
            background = glass(context, 16)
            setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
            inputType = when {
                number -> android.text.InputType.TYPE_CLASS_NUMBER
                password -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                else -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            }
            setSingleLine()
        }

    fun toggle(context: Context, title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, dp(context, 10), 0, dp(context, 4))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(text(context, title, 15f, TEXT))
                addView(text(context, desc, 12f, MUTED))
            })
            addView(android.widget.Switch(context).apply {
                isChecked = checked
                thumbTintList = android.content.res.ColorStateList.valueOf(TEXT)
                trackTintList = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(ACCENT, 0x55FFFFFF),
                )
                setOnCheckedChangeListener { _, value -> onChange(value) }
            })
        }
}
