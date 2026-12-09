package com.philipthamm.crimp360

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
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
                attachBoard(this, width = 0, weight = 1.15f)
                addView(view.controls, LinearLayout.LayoutParams(0, -2, 1f))
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            attachBoard(this, height = 0, weight = 1f)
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
    AlertDialog.Builder(this).setTitle("End workout?")
        .setNegativeButton("Keep workout", null)
        .setPositiveButton("End") { _, _ ->
            item.stop(now)
            finishWorkout(item)
        }.show()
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
    showSummary(session)
}

internal class WorkoutScreen(private val host: MainActivity, private val workout: Workout) {
    private val handler = Handler(Looper.getMainLooper())
    private var lastCheckpoint = host.now
    private var lastStep: Step? = null
    private val phase = host.text("", 18f, PAPER, bold = true).apply {
        gravity = Gravity.CENTER
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val timer = host.text("", 60f, PAPER, bold = true).apply {
        gravity = Gravity.CENTER
        fontFeatureSettings = "tnum"
        includeFontPadding = false
    }
    private val position = host.text("", 16f, MUTED).apply { gravity = Gravity.CENTER }
    private val info = host.text("", 15f, PAPER).apply { gravity = Gravity.CENTER }
    private val fingers = host.text("", 13f, MUTED).apply { gravity = Gravity.CENTER }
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

    val controls = host.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(host.dp(12), host.dp(4), host.dp(12), host.dp(8))
        addView(phase)
        addView(timer)
        addView(position)
        addView(info)
        addView(fingers)
        addView(counts.apply { setPadding(0, host.dp(4), 0, 0) })
        addView(progress, LinearLayout.LayoutParams(-1, host.dp(12)))
        addView(confirm, LinearLayout.LayoutParams(-2, host.dp(48)))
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

    fun paint() {
        if (workout.finished) return
        val step = workout.current
        val exercise = workout.exercise
        val needsBoard = workout.needsBoard
        val upcoming = step.phase != Phase.HOLD || needsBoard || workout.displayedPhase == "Resume in"
        phase.setIfChanged(when {
            needsBoard -> "Set the board"
            workout.isPaused -> "Paused"
            else -> workout.displayedPhase
        })
        timer.visibility = if (needsBoard) View.GONE else View.VISIBLE
        timer.setIfChanged(clock(workout.remaining.secondsUp().toLong()))
        position.visibility = if (needsBoard) View.VISIBLE else View.GONE
        position.setIfChanged("Turn to ${exercise.grip.position.label.lowercase(Locale.ROOT)}")
        info.setIfChanged((if (upcoming) "Next · " else "") + exercise.description)
        fingers.setIfChanged(fingerLabel(exercise.fingers))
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
        host.board.show(exercise.grip.position, exercise, demonstrate = needsBoard)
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
