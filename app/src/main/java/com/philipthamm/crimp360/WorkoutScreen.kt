package com.philipthamm.crimp360

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun MainActivity.start(plan: Plan) {
    if (failure != null || workout != null || plan.issue() != null) return
    val item = Workout(plan, System.currentTimeMillis(), now)
    if (!checkpoint(item)) {
        toast("Could not save this workout.")
        return
    }
    save(library.copy(lastPlan = plan.id))
    workout = item
    AppUpdates.workoutActive = true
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
            addView(line().apply {
                addView(column().apply {
                    attachBoard(this, height = 0, weight = 1f)
                    addView(view.clockControls, LinearLayout.LayoutParams(-1, -2))
                }, LinearLayout.LayoutParams(0, -1, 1.15f))
                addView(view.controls, LinearLayout.LayoutParams(0, -2, 1f))
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            attachBoard(this, height = 0, weight = 1f)
            addView(view.clockControls, LinearLayout.LayoutParams(-1, -2))
            addView(view.controls, LinearLayout.LayoutParams(-1, -2))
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
    AppUpdates.workoutActive = false
    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    if (session.finished && session.completed == item.totalHolds) showCelebration(session)
    else showSummary(session)
}

internal class WorkoutScreen(private val host: MainActivity, private val workout: Workout) {
    private val handler = Handler(Looper.getMainLooper())
    private var lastCheckpoint = host.now
    private var lastStep: Step? = null
    private var displayedExercise: Exercise? = null
    private val phase = host.text("", 18f, PAPER, bold = true).apply {
        gravity = Gravity.CENTER
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val timer = host.text("", 42f, PAPER, bold = true).apply {
        gravity = Gravity.CENTER
        fontFeatureSettings = "tnum"
        includeFontPadding = false
        isSingleLine = true
        padding(18, 0)
        setAutoSizeTextTypeUniformWithConfiguration(18, 42, 1, TypedValue.COMPLEX_UNIT_SP)
    }
    private val phaseRing = PhaseRing(host)
    private val countdown = FrameLayout(host).apply {
        addView(phaseRing, FrameLayout.LayoutParams(-1, -1))
        addView(timer, FrameLayout.LayoutParams(-1, -1))
    }
    private val position = host.text("", 16f, MUTED).apply { gravity = Gravity.CENTER }
    private val nextGrip = host.text("Next grip", 13f, MUTED).apply { gravity = Gravity.CENTER }
    private val properties = host.column()
    private val counts = host.text("", 14f, MUTED).apply { gravity = Gravity.CENTER }
    private val confirm = host.button("Board is ready", primary = true) {
        control { workout.confirmBoard(host.now) }
    }
    private val previous = host.iconButton(R.drawable.ic_previous, "Previous step") {
        control { workout.previous(host.now) }
    }
    private val pause = host.iconButton(R.drawable.ic_pause, "Pause workout") {
        control { if (workout.isPaused) workout.resume(host.now) else workout.pause(host.now) }
    }
    private val next = host.iconButton(R.drawable.ic_next, "Next step") { control { workout.next(host.now) } }
    private val skip = host.iconButton(R.drawable.ic_skip, "Skip hang") { control { workout.skipHang(host.now) } }
    private val end = host.iconButton(R.drawable.ic_stop, "End workout", host::requestStop)
    private val progress = ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progressTintList = ColorStateList.valueOf(MINT)
    }

    val clockControls = host.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(host.dp(12), host.dp(4), host.dp(12), 0)
        addView(phase)
        addView(countdown, LinearLayout.LayoutParams(host.dp(152), host.dp(152)).apply {
            topMargin = host.dp(4)
            bottomMargin = host.dp(8)
        })
    }

    val controls = host.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(host.dp(12), 0, host.dp(12), host.dp(8))
        addView(position)
        addView(nextGrip)
        addView(properties, LinearLayout.LayoutParams(-1, -2))
        addView(counts.apply { setPadding(0, host.dp(4), 0, 0) })
        addView(progress, LinearLayout.LayoutParams(-1, host.dp(12)))
        addView(confirm, LinearLayout.LayoutParams(-2, host.dp(52)))
        addView(host.line().apply {
            gravity = Gravity.CENTER
            listOf(previous, pause, next, skip, end).forEach {
                val params = LinearLayout.LayoutParams(host.dp(48), host.dp(48))
                params.marginStart = host.dp(3)
                params.marginEnd = host.dp(3)
                addView(it, params)
            }
        })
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
                    host.toast("Workout paused because progress could not be saved.")
                }
                lastCheckpoint = now
            }
            lastStep = workout.current
            paint()
            handler.postDelayed(this, 75)
        }
    }

    fun resumeTicks() {
        close()
        paint()
        if (!workout.finished) handler.post(beat)
    }

    fun close() = handler.removeCallbacks(beat)

    fun continueWorkout() = control { workout.resume(host.now) }

    fun paint() {
        if (workout.finished) return
        val step = workout.current
        val exercise = workout.exercise
        val needsBoard = workout.needsBoard
        val adjustingBoard = workout.adjustingBoard
        val hanging = workout.isHolding && !workout.isPaused
        val upcoming = step.phase != Phase.HOLD || needsBoard || workout.displayedPhase == "Resume in"
        phase.setIfChanged(when {
            needsBoard -> "Set the board"
            workout.isPaused -> "Paused"
            else -> workout.displayedPhase
        })
        countdown.visibility = if (needsBoard) View.GONE else View.VISIBLE
        timer.setIfChanged(clock(workout.remaining.secondsUp().toLong()))
        phaseRing.update(workout.phaseProgress, hanging)
        position.visibility = if (needsBoard || adjustingBoard) View.VISIBLE else View.GONE
        position.setIfChanged("Turn to ${exercise.grip.position.label.lowercase(Locale.ROOT)}")
        nextGrip.visibility = if (upcoming && !needsBoard && !adjustingBoard) View.VISIBLE else View.GONE
        if (displayedExercise != exercise) {
            displayedExercise = exercise
            properties.removeAllViews()
            properties.addView(host.exerciseProperties(exercise))
        }
        counts.setIfChanged("Set ${step.set}/${exercise.sets}   Rep ${step.repetition}/${exercise.repetitions}" +
            "   ·   ${workout.completed}/${workout.totalHolds} hangs")
        progress.progress = workout.progress
        confirm.visibility = if (needsBoard) View.VISIBLE else View.GONE
        previous.isEnabled = workout.canBack
        pause.isEnabled = !needsBoard
        next.isEnabled = !needsBoard
        skip.isEnabled = !needsBoard && workout.canSkip
        listOf(previous, pause, next, skip).forEach { it.alpha = if (it.isEnabled) 1f else .38f }
        pause.setImageResource(if (workout.isPaused) R.drawable.ic_play else R.drawable.ic_pause)
        pause.contentDescription = if (workout.isPaused) "Resume workout" else "Pause workout"
        pause.tooltipText = pause.contentDescription
        host.board.show(exercise.grip.position, exercise, demonstrate = needsBoard,
            loopAdjustment = adjustingBoard, hanging = hanging)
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

private class PhaseRing(context: Context) : View(context) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PANEL
        style = Paint.Style.STROKE
        strokeWidth = context.dp(6).toFloat()
    }
    private val arc = Paint(track).apply { color = MINT; strokeCap = Paint.Cap.ROUND }
    private val bounds = RectF()

    private var progress = 0f

    fun update(fraction: Float, hanging: Boolean) {
        val color = if (hanging) 0xffff646e.toInt() else MINT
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
    render(Screen.SUMMARY, if (session.finished) "Workout complete" else "Workout ended", ::showHome) {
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
