package com.philipthamm.crimp360

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

internal const val HANG_RED = 0xffff646e.toInt()

@SuppressLint("ViewConstructor")
internal class WorkoutTimeline(context: Context, private val workout: Workout) : View(context) {
    private val paint = Paint()
    private val orange = context.accentColor
    private val halfHeight = context.dp(3).toFloat()

    override fun onDraw(canvas: Canvas) {
        val top = height / 2f - halfHeight
        val bottom = height / 2f + halfHeight
        var left = 0f
        workout.steps.forEachIndexed { index, step ->
            val right = workout.segmentEnd(index) * width
            paint.color = if (step.phase == Phase.HOLD) HANG_RED else orange
            canvas.drawRect(left, top, right, bottom, paint)
            left = right
        }
        paint.color = 0xc8000000.toInt()
        canvas.drawRect(0f, top, workout.timelineProgress * width, bottom, paint)
    }
}

internal class RingTouch(
    private val host: MainActivity,
    private val workout: Workout,
    private val redraw: () -> Unit,
    private val finish: (Boolean) -> Unit,
) : View.OnTouchListener {
    private val slop = ViewConfiguration.get(host).scaledTouchSlop
    private var x = 0f
    private var y = 0f
    private var angle = 0f
    private var fraction = 0f
    private var step: Step? = null
    private var dragging = false

    override fun onTouch(view: View, event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_DOWN && step == null) return false
        val dx = event.x - view.width / 2f
        val dy = event.y - view.height / 2f
        val turn = (atan2(dx, -dy) / (2 * PI)).toFloat()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!workout.canSeek) return false
                fraction = workout.phaseProgress
                val radius = view.width / 2f - host.dp(6)
                val distance = hypot(hypot(dx, dy) - radius, turnDelta(turn, fraction) * radius * 2 * PI.toFloat())
                if (distance > host.dp(24)) return false
                step = workout.current
                dragging = false
                angle = turn
                x = event.x
                y = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (step !== workout.current || !workout.canSeek || dragging && !workout.seeking) return true
                if (!dragging) {
                    if (hypot(event.x - x, event.y - y) < slop) return true
                    dragging = true
                    host.cue.stop()
                }
                fraction = (fraction + turnDelta(turn, angle)).coerceIn(0f, 1f)
                angle = turn
                workout.previewSeek(fraction)
                redraw()
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                if (dragging && workout.seeking) finish(event.actionMasked == MotionEvent.ACTION_CANCEL)
                else if (!dragging && event.actionMasked == MotionEvent.ACTION_UP) view.performClick()
                step = null
            }
        }
        return true
    }
}
