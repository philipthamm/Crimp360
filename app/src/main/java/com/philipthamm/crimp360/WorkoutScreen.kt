package com.philipthamm.crimp360

import android.annotation.SuppressLint
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val BOARD_SETTLE_MILLIS = 3500L

internal fun MainActivity.start(plan: Plan) {
    if (failure != null || workout != null || plan.issue(allowLegacyDuration = true) != null) return
    if (!AppUpdates.reserveWorkout(this)) {
        toast("An update is installing. Try again shortly.")
        return
    }
    val item = Workout(plan, System.currentTimeMillis(), now)
    if (!checkpoint(item)) {
        AppUpdates.releaseWorkout(this)
        toast("Could not save this workout.")
        return
    }
    save(library.copy(lastPlan = plan.id))
    workout = item
    if (settings.getBoolean("sound", true)) cue.prepare()
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    showWorkout()
}

internal fun MainActivity.showWorkout() {
    val item = workout ?: return showHome()
    workoutScreen?.close()
    val view = WorkoutScreen(this, item)
    workoutScreen = view
    render(Screen.WORKOUT, item.plan.name, useBoard = true) {
        addView(view.topControls, LinearLayout.LayoutParams(-1, -2))
        if (wide) {
            board.setWorkoutInset(0f)
            addView(line().apply {
                addView(column().apply {
                    addView(view.model, LinearLayout.LayoutParams(-1, 0, 1f))
                    addView(view.clockControls, LinearLayout.LayoutParams(-1, -2))
                }, LinearLayout.LayoutParams(0, -1, 1.15f))
                addView(column().apply {
                    addView(View(this@showWorkout), LinearLayout.LayoutParams(0, 0, 1f))
                    addView(view.controls, LinearLayout.LayoutParams(-1, -2))
                }, LinearLayout.LayoutParams(0, -1, 1f))
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            addView(view.portrait(), LinearLayout.LayoutParams(-1, 0, 1f))
        }
    }
    view.resumeTicks()
}

internal fun MainActivity.endWorkout() {
    val item = workout ?: return
    cue.stop()
    item.stop(now)
    finishWorkout(item)
}

internal fun MainActivity.finishWorkout(item: Workout) {
    if (workout !== item) return
    val session = item.snapshot()
    workoutScreen?.close()
    if (!save(library.copy(history = library.history.filterNot { it.id == session.id } + session))) {
        checkpoint(item)
        val dialog = AppDialog(this, "Workout could not be saved", R.drawable.ic_save)
        dialog.action("Retry", R.drawable.ic_repeat) { finishWorkout(item) }
        dialog.show()
        return
    }
    store.clearCheckpoint()
    workout = null
    workoutScreen = null
    AppUpdates.releaseWorkout(this)
    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    if (session.finished) showCelebration(session)
    else showHome()
}

internal class WorkoutScreen(private val host: MainActivity, private val workout: Workout) {
    private val handler = Handler(Looper.getMainLooper())
    private var lastCheckpoint = host.now
    private var lastStep: Step? = null
    private var displayedExercise: Exercise? = null
    private var propertyPopup: PopupWindow? = null
    private val phase = FlipInstruction(host, 18f, PAPER, bold = true).apply {
        gravity = Gravity.CENTER
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val timerSize = if (host.wide) 42 else 55
    private val timer = host.text("", timerSize.toFloat(), PAPER, bold = true).apply {
        gravity = Gravity.CENTER
        fontFeatureSettings = "tnum"
        includeFontPadding = false
        isSingleLine = true
        padding(18, 0)
        setAutoSizeTextTypeUniformWithConfiguration(18, timerSize, 1, TypedValue.COMPLEX_UNIT_SP)
    }
    private val phaseRing = ProgressRing(host, 6, handle = true)
    private val countdown = FrameLayout(host).apply {
        addView(phaseRing, FrameLayout.LayoutParams(-1, -1))
        addView(timer.apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
            FrameLayout.LayoutParams(-1, -1))
        foreground = host.ripple(Color.TRANSPARENT, 150)
        isFocusable = true
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(view: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(view, info)
                info.className = "android.widget.Button"
            }
        }
        setOnClickListener { togglePause() }
        setOnTouchListener(RingTouch(host, workout, ::paint) { cancel ->
            control { workout.finishSeek(host.now, cancel) }
        })
    }
    private val position = FlipInstruction(host, 14f, MUTED)
    val model = FrameLayout(host).apply {
        host.attachBoard(this)
    }
    private val properties = host.line().apply {
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
    }
    val topControls = host.line().apply {
        setPadding(host.dp(12), host.dp(4), host.dp(12), 0)
        addView(host.roundIconButton(R.drawable.ic_stop, "End workout", 0xffd77e7e.toInt(), host::endWorkout))
        addView(properties, LinearLayout.LayoutParams(0, -2, 1f))
    }
    private val reps = WorkoutCounter(host, "Reps", 0xffe0b2f3.toInt())
    private val hangs = WorkoutCounter(host, "Hangs", 0xffffcb6b.toInt())
    private val elapsedTime = totalTimeView(Gravity.START)
    private val remainingTime = totalTimeView(Gravity.END)
    private val previous = host.iconButton(R.drawable.ic_previous, "Previous step") {
        control { workout.previous(host.now) }
    }
    private val pause = host.iconButton(R.drawable.ic_pause, "Pause workout", ::togglePause)
    private val next = host.iconButton(R.drawable.ic_next, "Next step") { control { workout.next(host.now) } }
    private val skip = host.iconButton(R.drawable.ic_skip, "Skip hang") { control { workout.skip(host.now) } }
    private val progress = WorkoutTimeline(host, workout)
    private val transport = host.line().apply {
        gravity = Gravity.CENTER
        listOf(previous, pause, next, skip).forEach {
            addView(it, LinearLayout.LayoutParams(host.dp(48), host.dp(48)).apply {
                marginStart = host.dp(3)
                marginEnd = host.dp(3)
            })
        }
    }

    val clockControls = host.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(host.column().apply {
            gravity = Gravity.CENTER
            addView(phase, LinearLayout.LayoutParams(-1, -2))
            addView(position, LinearLayout.LayoutParams(-1, -2))
        }, LinearLayout.LayoutParams(-1, host.dp(50)))
        val diameter = host.dp(if (host.wide) 164 else 184)
        addView(countdown, LinearLayout.LayoutParams(diameter, diameter).apply {
            bottomMargin = host.dp(10)
        })
    }

    val controls = host.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(host.dp(12), 0, host.dp(12), host.dp(8))
        addView(host.line().apply {
            gravity = Gravity.CENTER
            listOf(reps, hangs).forEach {
                addView(it, LinearLayout.LayoutParams(host.dp(64), host.dp(64)).apply {
                    marginStart = host.dp(6)
                    marginEnd = host.dp(6)
                })
            }
        })
        addView(progress, LinearLayout.LayoutParams(-1, host.dp(12)))
        addView(host.line().apply {
            addView(elapsedTime, LinearLayout.LayoutParams(0, -1, 1f))
            addView(transport, LinearLayout.LayoutParams(-2, -1))
            addView(remainingTime, LinearLayout.LayoutParams(0, -1, 1f))
        }, LinearLayout.LayoutParams(-1, host.dp(52)))
    }

    private fun totalTimeView(alignment: Int) = host.text("", 12f, MUTED).apply {
        gravity = alignment or Gravity.CENTER_VERTICAL
        isSingleLine = true
        fontFeatureSettings = "tnum"
        setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, TypedValue.COMPLEX_UNIT_SP)
    }

    fun portrait() = FrameLayout(host).apply {
        addView(model, FrameLayout.LayoutParams(-1, -1))
        val overlay = host.column().apply {
            addView(clockControls, LinearLayout.LayoutParams(-1, -2))
            addView(controls, LinearLayout.LayoutParams(-1, -2))
        }
        addView(overlay, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        overlay.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            // Protect the controls while the WebView catches up with layout changes.
            model.clipBounds = Rect(0, 0, width, top)
            host.board.setWorkoutInset((bottom - top).toFloat() / height.coerceAtLeast(1))
        }
        addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val width = right - left
            val height = bottom - top
            val timerDiameter = minOf(host.dp(280), width * 3 / 4, height * 37 / 100)
            val counterDiameter = minOf(host.dp(80), width / 5, height * 12 / 100)
            countdown.resizeSquare(timerDiameter)
            listOf(reps, hangs).forEach { it.resizeSquare(counterDiameter) }
        }
    }

    private fun View.resizeSquare(diameter: Int) {
        if (layoutParams.width == diameter) return
        layoutParams = layoutParams.apply {
            width = diameter
            height = diameter
        }
    }

    private val beat = object : Runnable {
        override fun run() {
            if (host.workout !== workout) return
            val now = host.now
            val sound = host.settings.getBoolean("sound", true)
            workout.tick(now,
                cue = { if (sound) host.cue.play(it) },
                midpoint = { if (sound) host.cue.playMidpoint() })
            if (workout.finished) {
                host.finishWorkout(workout)
                return
            }
            if (!workout.isPaused &&
                (lastStep != workout.current || now - lastCheckpoint >= 2000)) {
                if (!host.checkpoint(workout)) {
                    workout.pause(now, interrupted = true)
                    host.cue.stop()
                    host.toast("Workout paused because progress could not be saved.")
                }
                lastCheckpoint = now
            }
            lastStep = workout.current
            paint()
            handler.postDelayed(this, 50)
        }
    }

    fun resumeTicks() {
        close()
        paint()
        if (host.settings.getBoolean("sound", true)) workout.playCountdown(host.cue::play)
        if (!workout.finished) handler.post(beat)
    }

    fun close() {
        workout.finishSeek(host.now, cancel = true)
        handler.removeCallbacks(beat)
        propertyPopup?.dismiss()
        phase.shimmer(false)
        position.shimmer(false)
    }

    private fun togglePause() =
        control { if (workout.isPaused) workout.resume(host.now) else workout.pause(host.now) }

    fun paint() {
        if (workout.finished) return
        val step = workout.current
        val exercise = workout.exercise
        val needsBoard = workout.needsBoard
        val adjustingBoard = workout.adjustingBoard
        val hanging = workout.isHolding && !workout.isPaused
        val paused = workout.isPaused
        val flipNeeded = needsBoard || adjustingBoard
        val warmUp = step.phase == Phase.WARM_UP
        val instruction = workout.boardInstruction
        val headline = if (paused && !warmUp) "Paused" else workout.displayedPhase
        val mainInstruction = headline == instruction
        val detail = when {
            paused && warmUp -> "Paused"
            flipNeeded && !mainInstruction -> instruction
            else -> ""
        }
        phase.setIfChanged(headline)
        phase.shimmer(mainInstruction && flipNeeded && !paused)
        position.visibility = if (detail.isEmpty()) View.GONE else View.VISIBLE
        position.setIfChanged(detail)
        position.shimmer(detail == instruction && !paused)
        val time = clock(workout.remaining.secondsUp().toLong())
        val elapsed = clock(workout.workoutElapsed / 1000)
        val remaining = clock(workout.workoutRemaining.secondsUp().toLong())
        elapsedTime.setIfChanged(elapsed)
        elapsedTime.describeIfChanged("Elapsed workout time, $elapsed")
        remainingTime.setIfChanged(remaining)
        remainingTime.setColorIfChanged(if (paused) 0xffa4acab.toInt() else MUTED)
        remainingTime.describeIfChanged("Remaining workout time, $remaining")
        val action = if (workout.isPaused) "Resume workout" else "Pause workout"
        timer.setIfChanged(time)
        timer.setColorIfChanged(if (paused) 0xffbdc7c4.toInt() else PAPER)
        countdown.describeIfChanged("$action, $time remaining")
        phaseRing.update(workout.phaseProgress, when {
            workout.isSetup -> 0xffadb3b3.toInt()
            hanging -> HANG_RED
            else -> host.accentColor
        })
        if (displayedExercise != exercise) {
            displayedExercise = exercise
            propertyPopup?.dismiss()
            properties.removeAllViews()
            properties.addWorkoutProperties(exercise, ::showProperty)
        }
        reps.update(step.repetition, exercise.repetitions)
        hangs.update(workout.completed, workout.totalHolds)
        progress.invalidate()
        next.isEnabled = workout.canNext
        next.alpha = if (next.isEnabled) 1f else .38f
        previous.isEnabled = workout.canBack
        val skipAction = if (workout.skipsExercise) "Skip exercise" else "Skip hang"
        if (skip.contentDescription != skipAction) {
            skip.contentDescription = skipAction
            skip.tooltipText = skipAction
        }
        skip.isEnabled = workout.canSkip
        previous.alpha = if (previous.isEnabled) 1f else .38f
        skip.alpha = if (skip.isEnabled) 1f else .38f
        if (pause.contentDescription != action) {
            pause.setImageResource(if (workout.isPaused) R.drawable.ic_play else R.drawable.ic_pause)
            pause.contentDescription = action
            pause.tooltipText = action
        }
        val loopAdjustment = (needsBoard || adjustingBoard) && workout.remaining > BOARD_SETTLE_MILLIS
        val preparing = needsBoard || step.phase == Phase.WARM_UP || (adjustingBoard && step.phase == Phase.TRANSITION)
        val previewPhase = if (preparing && !workout.isPaused) "${step.exercise}:${step.phase.name}" else null
        host.board.show(exercise.grip.position, exercise, workout = true,
            loopAdjustment = loopAdjustment, hanging = hanging, previewPhase = previewPhase)
    }

    private fun showProperty(anchor: View, title: String, value: String) {
        propertyPopup?.dismiss()
        val contents = host.column().apply {
            padding(16, 12)
            addView(host.text(title, 18f, bold = true).apply { isAccessibilityHeading = true })
            addView(host.text(value, 16f, MUTED).apply { setPadding(0, host.dp(4), 0, 0) })
        }
        propertyPopup = PopupWindow(contents,
            host.dp(minOf(280, host.resources.configuration.screenWidthDp - 32)), -2, true).apply {
            setBackgroundDrawable(host.panel(PANEL, 18))
            elevation = host.dp(8).toFloat()
            isOutsideTouchable = true
            showAsDropDown(anchor, 0, host.dp(6), Gravity.END)
        }
    }

    private fun control(action: () -> Unit) {
        host.cue.stop()
        action()
        if (workout.finished) {
            host.finishWorkout(workout)
        } else {
            if (!host.checkpoint(workout)) {
                workout.pause(host.now, interrupted = true)
                host.cue.stop()
                host.toast("Workout paused because progress could not be saved.")
            } else if (host.settings.getBoolean("sound", true)) {
                workout.playCountdown(host.cue::play)
            }
            lastCheckpoint = host.now
            paint()
        }
    }

    private fun TextView.setIfChanged(value: String) {
        if (text.toString() != value) text = value
    }

    private fun TextView.setColorIfChanged(color: Int) {
        if (currentTextColor != color) setTextColor(color)
    }
}

@SuppressLint("ViewConstructor")
private class FlipInstruction(
    context: Context, size: Float, color: Int, bold: Boolean = false,
) : TextView(context) {
    private val gradient = LinearGradient(0f, 0f, 1f, 0f,
        intArrayOf(color, context.accentColor, color), null, Shader.TileMode.CLAMP)
    private val transform = Matrix()
    private val sweep = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2100L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { invalidate() }
    }

    init {
        gravity = Gravity.CENTER
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    fun shimmer(enabled: Boolean) {
        val animate = enabled && ValueAnimator.areAnimatorsEnabled()
        if (animate == sweep.isStarted) return
        if (animate) sweep.start() else sweep.cancel()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val lines = layout
        if (sweep.isStarted && lines != null && lines.lineCount > 0) {
            val left = (0 until lines.lineCount).minOf(lines::getLineLeft)
            val right = (0 until lines.lineCount).maxOf(lines::getLineRight)
            val band = (right - left).coerceAtLeast(1f) * .28f
            val center = left - band + (right - left + 2 * band) * (sweep.animatedValue as Float)
            transform.setScale(2 * band, 1f)
            transform.postTranslate(center - band, 0f)
            gradient.setLocalMatrix(transform)
            paint.shader = gradient
        }
        super.onDraw(canvas)
        paint.shader = null
    }

    override fun onDetachedFromWindow() {
        shimmer(false)
        super.onDetachedFromWindow()
    }
}

private fun View.describeIfChanged(value: String) {
    if (contentDescription != value) contentDescription = value
}

@SuppressLint("ViewConstructor")
private class WorkoutCounter(context: Context, private val label: String, private val color: Int) : FrameLayout(context) {
    private val ring = ProgressRing(context, 3, (color and 0x00ffffff) or 0x40000000)
    private val count = context.text("", 14f, bold = true).apply {
        gravity = Gravity.CENTER
        isSingleLine = true
        includeFontPadding = false
        setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, TypedValue.COMPLEX_UNIT_SP)
    }

    init {
        addView(ring, LayoutParams(-1, -1))
        addView(context.column().apply {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(context.text(label, 11f, MUTED).apply { gravity = Gravity.CENTER })
            addView(count, LinearLayout.LayoutParams(-1, context.dp(18)))
        }, LayoutParams(-1, -2, Gravity.CENTER).apply {
            marginStart = context.dp(6)
            marginEnd = context.dp(6)
        })
    }

    fun update(current: Int, total: Int) {
        val value = "$current/$total"
        if (count.text == value) return
        count.text = value
        describeIfChanged("$label, $current of $total")
        ring.update(current.toFloat() / total, color)
    }
}

@SuppressLint("ViewConstructor")
internal class ProgressRing(context: Context, stroke: Int, trackColor: Int = PANEL, private val handle: Boolean = false) : View(context) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = trackColor
        style = Paint.Style.STROKE
        strokeWidth = context.dp(stroke).toFloat()
    }
    private val arc = Paint(track).apply { color = context.accentColor; strokeCap = Paint.Cap.ROUND }
    private val bounds = RectF()
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    private var progress = 0f

    fun update(fraction: Float, color: Int) {
        if (progress == fraction && arc.color == color) return
        progress = fraction
        arc.color = color
        invalidate()
    }


    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val inset = if (handle) context.dp(6).toFloat() else track.strokeWidth / 2 + 1
        bounds.set(inset, inset, w - inset, h - inset)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawOval(bounds, track)
        if (progress > 0) canvas.drawArc(bounds, -90f, progress * 360f, false, arc)
        if (handle) {
            dot.color = arc.color
            canvas.save()
            canvas.rotate(progress * 360f, bounds.centerX(), bounds.centerY())
            canvas.drawCircle(bounds.centerX(), bounds.top, bounds.top, dot)
            canvas.restore()
        }
    }
}

internal fun MainActivity.showSummary(session: Session) {
    render(Screen.SUMMARY, "Workout complete", ::showHome) {
        scrollBody {
            addView(text(session.plan.name, 22f, PAPER, true).apply { padding(0, 10) })
            addView(text("${session.completed}/${session.plan.exercises.sumOf { it.repetitions }} hangs", 28f, accentColor, true))
            addView(text("${session.skipped} skipped · ${clock(session.elapsed / 1000)} training", 16f, MUTED).apply { padding(0, 10) })
            addView(button("View workout", action = { showDetails(session) }))
            addView(button("Done", primary = true, action = ::showHome))
        }
    }
}

internal fun Session.localDate() = Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()).toLocalDate()

internal fun Session.dateTimeLabel(): String = DateTimeFormatter.ofPattern("MMM d, uuuu · HH:mm", Locale.ENGLISH)
    .format(Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()))
