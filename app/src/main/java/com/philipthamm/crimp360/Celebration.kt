package com.philipthamm.crimp360

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

private const val CELEBRATION_MILLIS = 2000L

internal fun MainActivity.showCelebration(session: Session) {
    val message = text("Well done!", 40f, PAPER, bold = true).apply {
        gravity = Gravity.CENTER
        isAccessibilityHeading = true
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        setBackgroundColor(BG)
        padding(18, 8)
    }
    render(Screen.SUMMARY, null) {
        addView(FrameLayout(this@showCelebration).apply {
            addView(ConfettiView(context), FrameLayout.LayoutParams(-1, -1))
            addView(message, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }, LinearLayout.LayoutParams(-1, 0, 1f))
    }
    scope.launch {
        delay(CELEBRATION_MILLIS)
        if (message.isAttachedToWindow) showSummary(session)
    }
}

private class ConfettiView(context: Context) : View(context) {
    private data class Piece(val x: Float, val y: Float, val drift: Float, val angle: Float, val size: Float, val color: Int)

    private val colors = intArrayOf(0xff90e9c3.toInt(), 0xffffcb6b.toInt(), RED, 0xff9ec8ff.toInt())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val started = SystemClock.uptimeMillis()
    private val animated = ValueAnimator.areAnimatorsEnabled()
    private val pieces = Random(23).let { random ->
        List(38) { index ->
            Piece(
                x = 0.1f + random.nextFloat() * 0.8f,
                y = 0.05f + random.nextFloat() * 0.64f,
                drift = (random.nextFloat() - 0.5f) * 0.15f,
                angle = random.nextFloat() * 360f,
                size = context.dp(random.nextInt(5, 10)).toFloat(),
                color = colors[index % colors.size],
            )
        }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val progress = if (animated) ((SystemClock.uptimeMillis() - started) / CELEBRATION_MILLIS.toFloat())
            .coerceIn(0f, 1f) else 0.55f
        for (piece in pieces) {
            val x = width * (piece.x + progress * piece.drift)
            val y = height * (piece.y + progress * 0.25f)
            paint.color = piece.color
            paint.alpha = (255 * (1f - (progress - 0.8f).coerceAtLeast(0f) * 5)).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.rotate(piece.angle + progress * 170f, x, y)
            canvas.drawRoundRect(x, y, x + piece.size, y + piece.size * 0.55f, 2f, 2f, paint)
            canvas.restore()
        }
        if (animated && progress < 1f) postInvalidateOnAnimation()
    }
}
