package dev.phantom.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * PHANTOM's own "glass" look: a slowly drifting aurora behind frosted, edge-lit panels.
 * Everything here is drawn by PHANTOM, nothing is copied from another system's design.
 */

/** Deep dark backdrop with soft colour blobs that drift slowly, like light moving under liquid. */
class GlassBackground(context: Context) : View(context) {

    private class Blob(
        val color: Int, val fx: Int, val fy: Int, val px: Float, val py: Float,
        val size: Float, val reach: Float,
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf((0x80 shl 24) or (color and 0xFFFFFF), (0x30 shl 24) or (color and 0xFFFFFF), 0),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
            )
        }
    }

    private val blobs = listOf(
        Blob(0xFF7C5CFF.toInt(), 1, 2, 0.0f, 1.0f, 0.62f, 0.34f),
        Blob(0xFF1FC8E3.toInt(), 2, 1, 2.1f, 0.4f, 0.52f, 0.38f),
        Blob(0xFFFF5C9A.toInt(), 1, 1, 4.0f, 2.6f, 0.46f, 0.30f),
        Blob(0xFF3B6BFF.toInt(), 3, 2, 1.3f, 3.3f, 0.40f, 0.36f),
    )

    private var phase = 0f
    private val animator = ValueAnimator.ofFloat(0f, (2 * Math.PI).toFloat()).apply {
        duration = 70_000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val animate = try {
            dev.phantom.app.runtime.GlobalStore.load(context).animatedBackground
        } catch (_: Exception) {
            true
        }
        if (animate && ValueAnimator.areAnimatorsEnabled()) animator.start() else invalidate()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Ui.BG)
        val w = width.toFloat()
        val h = height.toFloat()
        val big = max(w, h)
        for (b in blobs) {
            val cx = w * (0.5f + b.reach * sin(phase * b.fx + b.px))
            val cy = h * (0.5f + b.reach * cos(phase * b.fy + b.py))
            val r = big * b.size * (1f + 0.08f * sin(phase * 2 + b.px))
            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(r, r)
            canvas.drawCircle(0f, 0f, 1f, b.paint)
            canvas.restore()
        }
    }
}

/** A frosted panel: faint milky fill, a soft highlight in the corner and a bright edge that fades. */
class GlassDrawable(private val radius: Float, private val strength: Float = 1f) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
    private val box = RectF()

    private fun white(alpha: Int) = ((alpha * strength).toInt().coerceIn(0, 255) shl 24) or 0xFFFFFF

    override fun onBoundsChange(b: Rect) {
        box.set(b)
        box.inset(1f, 1f)
        fill.shader = LinearGradient(
            0f, b.top.toFloat(), 0f, b.bottom.toFloat(),
            intArrayOf(white(0x30), white(0x16), white(0x0E)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
        )
        shine.shader = RadialGradient(
            b.left + b.width() * 0.15f, b.top.toFloat(), max(b.width(), b.height()) * 0.65f,
            white(0x2C), white(0), Shader.TileMode.CLAMP,
        )
        edge.shader = LinearGradient(
            b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
            intArrayOf(white(0x90), white(0x18), white(0x50)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas) {
        canvas.drawRoundRect(box, radius, radius, fill)
        canvas.drawRoundRect(box, radius, radius, shine)
        canvas.drawRoundRect(box, radius, radius, edge)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Required by Drawable")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

object Motion {
    /** Gentle squash when pressed and a small liquid bounce when released. Does not eat the click. */
    fun pressable(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(110)
                        .setInterpolator(DecelerateInterpolator()).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(320)
                        .setInterpolator(OvershootInterpolator(2.4f)).start()
            }
            false
        }
    }

    /** Panels float up one after another. */
    fun rise(views: List<View>) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        views.forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationY = Ui.dp(v.context, 22).toFloat()
            v.animate().alpha(1f).translationY(0f).setStartDelay(i * 50L).setDuration(450)
                .setInterpolator(DecelerateInterpolator(1.6f)).start()
        }
    }
}
