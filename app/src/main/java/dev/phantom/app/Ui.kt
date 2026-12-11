package dev.phantom.app

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Small helpers so every screen shares one look. */
object Ui {
    const val BG = 0xFF0E1116.toInt()
    const val CARD = 0xFF1A1F27.toInt()
    const val CARD_HI = 0xFF242B36.toInt()
    const val TEXT = 0xFFE8EAED.toInt()
    const val MUTED = 0xFF9AA0A6.toInt()
    const val ACCENT = 0xFF7C5CFF.toInt()
    const val GOOD = 0xFF4CD08B.toInt()
    const val DANGER = 0xFFFF6B6B.toInt()

    fun dp(context: Context, v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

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
            setTextColor(if (danger) DANGER else TEXT)
            background = rounded(context, if (primary) ACCENT else CARD_HI, 14)
            setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
            setOnClickListener { onClick() }
        }

    fun card(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(context, CARD, 18)
        val p = dp(context, 16)
        setPadding(p, p, p, p)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(context, 12) }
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

    /** Keeps content clear of the status bar and navigation bar. */
    fun applyInsets(view: View, extraDp: Int = 16) {
        view.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            val pad = dp(v.context, extraDp)
            v.setPadding(bars.left + pad, bars.top + pad, bars.right + pad, bars.bottom + pad)
            insets
        }
    }
}
