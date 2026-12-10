package com.philipthamm.crimp360

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.TextView
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val BOARD_SETTLE_MILLIS = 3500L

internal fun MainActivity.start(plan: Plan) {
    if (failure != null || workout != null || plan.issue() != null) return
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
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    showWorkout()
}

internal fun MainActivity.showWorkout() {
    val item = workout ?: return showHome()
    workoutScreen?.close()
    val view = WorkoutScreen(this, item)
    workoutScreen = view
    render(Screen.WORKOUT, item.plan.name, useBoard = true) {
        if (wide) {
            board.setWorkoutInset(0f)
            addView(line().apply {
                addView(column().apply {
                    addView(view.model, LinearLayout.LayoutParams(-1, 0, 1f))
                    addView(view.clockControls, LinearLayout.LayoutParams(-1, -2))
                }, LinearLayout.LayoutParams(0, -1, 1.15f))
                addView(column().apply {
                    addView(view.properties, LinearLayout.LayoutParams(-1, -2))
                    addView(View(this@showWorkout), LinearLayout.LayoutParams(0, 0, 1f))
                    addView(view.controls, LinearLayout.LayoutParams(-1, -2))
                }, LinearLayout.LayoutParams(0, -1, 1f))
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            addView(view.properties, LinearLayout.LayoutParams(-1, -2))
            addView(view.portrait(), LinearLayout.LayoutParams(-1, 0, 1f))
        }
    }
    view.resumeTicks()
}

internal fun MainActivity.requestStop() {
    val item = workout ?: return
    if (item.finished) return finishWorkout(item)
    item.pause(now)
    cue.stop()
    checkpoint(item)
    workoutScreen?.paint()
    val confirmation = Dialog(this)
    confirmation.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val title = "End workout?"
    confirmation.setTitle(title)
    confirmation.setContentView(column().apply {
        background = panel(BG, 24)
        padding(20, 20)
        addView(text(title, 24f, bold = true).apply { isAccessibilityHeading = true })
        addView(button("Continue workout", primary = true) {
            confirmation.dismiss()
            workoutScreen?.continueWorkout()
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })
        addView(button("End workout") {
            confirmation.dismiss()
            item.stop(now)
            finishWorkout(item)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    })
    confirmation.show()
    confirmation.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setLayout(dp(minOf(380, resources.configuration.screenWidthDp - 40)), -2)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        setDimAmount(0.55f)
    }
}

internal fun MainActivity.finishWorkout(item: Workout) {
    if (workout !== item) return
    val session = item.snapshot()
    workoutScreen?.close()
    if (!save(library.copy(history = library.history.filterNot { it.id == session.id } + session))) {
        checkpoint(item)
        AlertDialog.Builder(this).setTitle("Workout could not be saved")
            .setPositiveButton("Retry") { _, _ -> finishWorkout(item) }.show()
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
    private val phase = host.text("", 18f, PAPER, bold = true).apply {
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
    private val phaseRing = ProgressRing(host, 6)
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
    }
    private val position = host.text("", 14f, MUTED).apply { gravity = Gravity.CENTER }
    val model = FrameLayout(host).apply {
        host.attachBoard(this)
    }
    val properties = host.line().apply {
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        setPadding(host.dp(12), host.dp(4), host.dp(12), 0)
    }
    private val sets = WorkoutCounter(host, "Sets", 0xff9ec8ff.toInt())
    private val reps = WorkoutCounter(host, "Reps", 0xffe0b2f3.toInt())
    private val hangs = WorkoutCounter(host, "Hangs", 0xffffcb6b.toInt())
    private val confirm = host.button("Board is ready", primary = true) {
        control { workout.confirmBoard(host.now) }
    }
    private val setupActions = host.line().apply {
        gravity = Gravity.CENTER
        addView(confirm, LinearLayout.LayoutParams(-2, -1))
        addView(host.iconButton(R.drawable.ic_stop, "End workout", host::requestStop),
            LinearLayout.LayoutParams(host.dp(48), host.dp(48)).apply { marginStart = host.dp(6) })
    }
    private val previous = host.iconButton(R.drawable.ic_previous, "Previous step") {
        control { workout.previous(host.now) }
    }
    private val pause = host.iconButton(R.drawable.ic_pause, "Pause workout", ::togglePause)
    private val next = host.iconButton(R.drawable.ic_next, "Next step") { control { workout.next(host.now) } }
    private val skip = host.iconButton(R.drawable.ic_skip, "Skip hang") { control { workout.skipHang(host.now) } }
    private val end = host.iconButton(R.drawable.ic_stop, "End workout", host::requestStop)
    private val progress = ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progressTintList = ColorStateList.valueOf(MINT)
    }
    private val transport = host.line().apply {
        gravity = Gravity.CENTER
        listOf(previous, pause, next, skip, end).forEach {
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
            listOf(sets, reps, hangs).forEach {
                addView(it, LinearLayout.LayoutParams(host.dp(64), host.dp(64)).apply {
                    marginStart = host.dp(6)
                    marginEnd = host.dp(6)
                })
            }
        })
        addView(progress, LinearLayout.LayoutParams(-1, host.dp(12)))
        addView(FrameLayout(host).apply {
            addView(transport, FrameLayout.LayoutParams(-1, -1))
            addView(setupActions, FrameLayout.LayoutParams(-1, -1))
        }, LinearLayout.LayoutParams(-1, host.dp(52)))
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
            listOf(sets, reps, hangs).forEach { it.resizeSquare(counterDiameter) }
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
            workout.tick(now) { seconds -> if (host.settings.getBoolean("sound", true)) host.cue.play(seconds) }
            if (workout.finished) {
                host.finishWorkout(workout)
                return
            }
            if (!workout.isPaused && !workout.needsBoard &&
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
        if (!workout.finished) handler.post(beat)
    }

    fun close() {
        handler.removeCallbacks(beat)
        propertyPopup?.dismiss()
    }

    fun continueWorkout() = control { workout.resume(host.now) }

    private fun togglePause() =
        control { if (workout.isPaused) workout.resume(host.now) else workout.pause(host.now) }

    fun paint() {
        if (workout.finished) return
        val step = workout.current
        val exercise = workout.exercise
        val needsBoard = workout.needsBoard
        val adjustingBoard = workout.adjustingBoard
        val hanging = workout.isHolding && !workout.isPaused
        phase.setIfChanged(if (workout.isPaused) "Paused" else workout.displayedPhase)
        val time = clock(workout.remaining.secondsUp().toLong())
        val action = if (workout.isPaused) "Resume workout" else "Pause workout"
        timer.setIfChanged(time)
        countdown.describeIfChanged("$action, $time remaining")
        phaseRing.update(workout.phaseProgress, when {
            needsBoard -> 0xffadb3b3.toInt()
            hanging -> 0xffff646e.toInt()
            else -> MINT
        })
        position.visibility = if (adjustingBoard) View.VISIBLE else View.GONE
        position.setIfChanged("Turn to ${exercise.grip.position.label.lowercase(Locale.ROOT)}")
        if (displayedExercise != exercise) {
            displayedExercise = exercise
            propertyPopup?.dismiss()
            properties.removeAllViews()
            properties.addWorkoutProperties(exercise, ::showProperty)
        }
        sets.update(step.set, exercise.sets)
        reps.update(step.repetition, exercise.repetitions)
        hangs.update(workout.completed, workout.totalHolds)
        progress.progress = workout.progress
        setupActions.visibility = if (needsBoard) View.VISIBLE else View.GONE
        transport.visibility = if (needsBoard) View.GONE else View.VISIBLE
        previous.isEnabled = workout.canBack
        skip.isEnabled = workout.canSkip
        previous.alpha = if (previous.isEnabled) 1f else .38f
        skip.alpha = if (skip.isEnabled) 1f else .38f
        if (pause.contentDescription != action) {
            pause.setImageResource(if (workout.isPaused) R.drawable.ic_play else R.drawable.ic_pause)
            pause.contentDescription = action
            pause.tooltipText = action
        }
        val loopAdjustment = (needsBoard || adjustingBoard) && workout.remaining > BOARD_SETTLE_MILLIS
        host.board.show(exercise.grip.position, exercise, workout = true,
            loopAdjustment = loopAdjustment, hanging = hanging)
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
                host.toast("Workout paused because progress could not be saved.")
            }
            lastCheckpoint = host.now
            paint()
        }
    }

    private fun TextView.setIfChanged(value: String) {
        if (text.toString() != value) text = value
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
internal class ProgressRing(context: Context, stroke: Int, trackColor: Int = PANEL) : View(context) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = trackColor
        style = Paint.Style.STROKE
        strokeWidth = context.dp(stroke).toFloat()
    }
    private val arc = Paint(track).apply { color = MINT; strokeCap = Paint.Cap.ROUND }
    private val bounds = RectF()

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
        val inset = track.strokeWidth / 2 + 1
        bounds.set(inset, inset, w - inset, h - inset)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawOval(bounds, track)
        if (progress > 0) canvas.drawArc(bounds, -90f, progress * 360f, false, arc)
    }
}

internal fun MainActivity.showSummary(session: Session) {
    render(Screen.SUMMARY, "Workout complete", ::showHome) {
        scrollBody {
            addView(text(session.plan.name, 22f, PAPER, true).apply { padding(0, 10) })
            addView(text("${session.completed}/${session.plan.exercises.sumOf { it.holdCount }} hangs", 28f, MINT, true))
            addView(text("${session.skipped} skipped · ${clock(session.elapsed / 1000)} training", 16f, MUTED).apply { padding(0, 10) })
            addView(button("View workout", action = { showDetails(session) }))
            addView(button("Done", primary = true, action = ::showHome))
        }
    }
}

internal fun Session.localDate() = Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()).toLocalDate()

internal fun Session.dateTimeLabel(): String = DateTimeFormatter.ofPattern("MMM d, uuuu · HH:mm", Locale.ENGLISH)
    .format(Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()))
