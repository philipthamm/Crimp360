package com.philipthamm.crimp360

import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToLong

private const val FINAL_COUNTDOWN_SECONDS = 3
private const val MIDPOINT_CLEARANCE_MILLIS = (FINAL_COUNTDOWN_SECONDS + 1) * 1000L
private const val ZERO_HOLD_MILLIS = 500L

internal enum class Phase(val label: String) {
    HOLD("Hang"), REST("Rest"),
    TRANSITION("Next exercise"), WARM_UP("Warm-up");
}

internal data class Step(val phase: Phase, val seconds: Int, val exercise: Int, val repetition: Int)

internal fun Plan.steps(): List<Step> = buildList {
    exercises.forEachIndexed { index, exercise ->
        val preparation = if (index == 0 || exercise.warmUp > 0) Phase.WARM_UP else Phase.TRANSITION
        add(Step(preparation, exercise.preparationSeconds(first = index == 0), index, 1))
        for (rep in 1..exercise.repetitions) {
            add(Step(Phase.HOLD, exercise.hang, index, rep))
            val rest = exercise.restAfter(rep)
            if (rep < exercise.repetitions && rest > 0) {
                add(Step(Phase.REST, rest, index, rep + 1))
            }
        }
    }
}

internal class Workout(val plan: Plan, private val started: Long, now: Long) {
    val steps = plan.steps()
    private val timeAfterStep = LongArray(steps.size + 1).apply {
        for (i in steps.indices.reversed()) {
            val step = steps[i]
            this[i] = this[i + 1] + step.seconds * 1000L + ZERO_HOLD_MILLIS
        }
    }
    private val holdIndices = steps.indices.filter { steps[it].phase == Phase.HOLD }
    private val results = linkedMapOf<Int, Interval>()
    private val id = newId()
    private var index = 0
    private var elapsed = 0L
    private var zeroTime = 0L
    private var lastTime = now
    // Seeking moves the cursor, never the actual time recorded in history.
    private var phaseMillis = 0L
    private var cursor = 0L
    private var preview: Long? = null
    private var leadIn: Long? = null
    private var zeroRemaining = 0L
    private var lastCue: Int? = null
    private var phaseMidpointPlayed = false
    private var leadInMidpointPlayed = false
    private var paused = false
    private var board: Position? = null
    var finished = false
        private set
    var aborted = false
        private set

    val current get() = steps[index]
    val exercise get() = plan.exercises[current.exercise]
    val remaining get() = preview ?: leadIn ?: (current.seconds * 1000L - cursor)
    val workoutElapsed get() = elapsed + zeroTime
    val workoutRemaining: Long
        get() {
            if (finished) return 0L
            val later = timeAfterStep[index + 1]
            val zeroHold = if (zeroRemaining > 0) zeroRemaining else ZERO_HOLD_MILLIS
            val pendingHang = if (leadIn != null) current.seconds * 1000L - cursor + ZERO_HOLD_MILLIS else 0L
            return remaining + zeroHold + pendingHang + later
        }
    private val timerMillis get() = (if (leadIn == null) current.seconds else PREP_SECONDS) * 1000L
    val phaseProgress get() = 1f - remaining / timerMillis.toFloat()
    val displayedPhase get() = when {
        needsBoard || current.phase == Phase.WARM_UP -> boardInstruction
        leadIn != null -> "Resume in"
        else -> current.phase.label
    }
    val boardInstruction get() = with(exercise.grip) {
        when {
            pinch -> "$label · one loop"
            board == BoardType.BLOCK -> "${position.label} · two loops"
            else -> "Flip to ${position.label.lowercase(Locale.ROOT)}"
        }
    }
    val needsBoard get() = board == null
    val isSetup get() = (needsBoard || adjustingBoard) && (current.phase != Phase.WARM_UP || exercise.warmUp == 0)
    val adjustingBoard get() = board != null && board != exercise.grip.position
    val isPaused get() = paused
    val isHolding get() = current.phase == Phase.HOLD && leadIn == null && zeroRemaining == 0L
    val completed get() = results.values.count { it.outcome == Outcome.COMPLETE }
    val totalHolds get() = holdIndices.size
    val canBack get() = index > 0
    val canNext get() = !finished
    val canSkip get() = canNext && holdIndices.any { it >= index }
    val skipsExercise get() = index == 0 && plan.exercises.size > 1
    private val starts = LongArray(steps.size + 1).apply {
        for (i in steps.indices) this[i + 1] = this[i] + steps[i].seconds * 1000L
    }
    fun segmentEnd(i: Int) = starts[i + 1].toFloat() / starts.last()
    val timelineProgress: Float get() {
        if (finished && !aborted) return 1f
        val position = if (leadIn == null) timerMillis - remaining else cursor
        return (starts[index] + position).toFloat() / starts.last()
    }

    val canSeek get() = !finished && zeroRemaining == 0L
    val seeking get() = preview != null

    fun previewSeek(progress: Float) {
        if (canSeek) preview = ((1.0 - progress.coerceIn(0f, 1f)) * timerMillis).roundToLong()
    }

    fun finishSeek(now: Long, cancel: Boolean = false) {
        val target = preview ?: return
        preview = null
        lastTime = now
        if (cancel) return
        lastCue = null
        if (leadIn != null) {
            leadIn = target
            leadInMidpointPlayed = target <= timerMillis / 2
        } else {
            cursor = timerMillis - target
            phaseMidpointPlayed = target <= timerMillis / 2
        }
    }

    fun tick(now: Long, cue: (Int) -> Unit = {}, midpoint: () -> Unit = {}) {
        val delta = (now - lastTime).coerceAtLeast(0)
        lastTime = now
        if (finished || paused || seeking || delta == 0L) return
        if (zeroRemaining > 0) {
            if (lastCue != 0) {
                playCountdown(cue)
                return
            }
            val used = min(zeroRemaining, delta)
            zeroRemaining -= used
            zeroTime += used
            if (zeroRemaining == 0L) {
                if (leadIn != null) {
                    board = exercise.grip.position
                    leadIn = null
                    lastCue = null
                } else {
                    if (steps.getOrNull(index + 1)?.phase == Phase.HOLD) board = exercise.grip.position
                    move(index + 1)
                }
                playCountdown(cue)
            }
            return
        }
        consumeTime(delta)
        if (remaining <= timerMillis / 2 && remaining > MIDPOINT_CLEARANCE_MILLIS) {
            if (leadIn != null) {
                if (!leadInMidpointPlayed) midpoint()
                leadInMidpointPlayed = true
            } else {
                if (!phaseMidpointPlayed) midpoint()
                phaseMidpointPlayed = true
            }
        }
        playCountdown(cue)
        if (remaining == 0L) {
            if (isHolding) record(index, Outcome.COMPLETE, phaseMillis)
            zeroRemaining = ZERO_HOLD_MILLIS
        }
    }

    fun playCountdown(cue: (Int) -> Unit) {
        if (finished || paused || seeking) return
        val seconds = remaining.secondsUp()
        if (seconds in 0..FINAL_COUNTDOWN_SECONDS && seconds != lastCue) {
            lastCue = seconds
            cue(seconds)
        }
    }

    fun pause(now: Long, interrupted: Boolean = false) {
        if (finished) return
        finishSeek(now, cancel = true)
        if (!paused && zeroRemaining == 0L) consumeTime((now - lastTime).coerceAtLeast(0))
        if (interrupted && isHolding) {
            if (phaseMillis > 0) record(index, Outcome.ABORTED, phaseMillis)
            phaseMillis = 0
            cursor = 0
            phaseMidpointPlayed = false
        }
        lastTime = now
        paused = true
    }

    fun resume(now: Long) {
        if (finished || !paused) return
        if (zeroRemaining > 0) {
            zeroRemaining = ZERO_HOLD_MILLIS
            lastCue = null
        } else if (leadIn == null) {
            leadInIfHolding()
        }
        lastTime = now
        paused = false
    }

    fun previous(now: Long) {
        if (finished || !canBack) return
        pause(now)
        if (current.phase == Phase.HOLD && phaseMillis > 0) record(index, Outcome.ABORTED, phaseMillis)
        move(index - 1)
        leadInIfHolding()
    }

    fun next(now: Long) {
        if (!canNext) return
        val wasPaused = paused
        pause(now)
        if (current.phase == Phase.HOLD) record(index, Outcome.SKIPPED, phaseMillis)
        move(index + 1)
        paused = wasPaused
        leadInIfHolding()
    }

    fun skip(now: Long) {
        if (finished) return
        val target = if (skipsExercise) {
            steps.indexOfFirst { it.exercise == 1 } - 1
        } else {
            holdIndices.firstOrNull { it >= index } ?: return
        }
        val wasPaused = paused
        pause(now)
        for (i in index..target) {
            if (steps[i].phase == Phase.HOLD) {
                record(i, Outcome.SKIPPED, if (i == index) phaseMillis else 0)
            }
        }
        move(target + 1)
        paused = wasPaused
        leadInIfHolding()
    }

    fun stop(now: Long) {
        if (finished) return
        pause(now)
        if (current.phase == Phase.HOLD && phaseMillis > 0) record(index, Outcome.ABORTED, phaseMillis)
        aborted = true
        finished = true
    }

    fun snapshot(): Session {
        val intervals = results.toMutableMap()
        if (!finished && current.phase == Phase.HOLD && phaseMillis > 0 &&
            intervals[index]?.outcome != Outcome.COMPLETE) {
            intervals[index] = interval(index, Outcome.ABORTED, phaseMillis)
        }
        return Session(id, plan, started, elapsed, finished && !aborted, intervals.toSortedMap().values.toList())
    }

    private fun move(target: Int) {
        phaseMillis = 0
        cursor = 0
        leadIn = null
        zeroRemaining = 0
        lastCue = null
        phaseMidpointPlayed = false
        if (target >= steps.size) {
            finished = true
            return
        }
        index = target
    }

    private fun leadInIfHolding() {
        if (!finished && current.phase == Phase.HOLD) {
            leadIn = PREP_SECONDS * 1000L
            lastCue = null
            leadInMidpointPlayed = false
        }
    }

    private fun interval(index: Int, outcome: Outcome, millis: Long): Interval {
        val step = steps[index]
        return Interval(step.exercise, step.repetition, millis, outcome)
    }

    private fun record(index: Int, outcome: Outcome, millis: Long) {
        val previous = results[index]
        if (previous?.outcome == Outcome.COMPLETE ||
            previous?.outcome == Outcome.SKIPPED && outcome == Outcome.ABORTED) return
        results[index] = interval(index, outcome, millis)
    }

    private fun consumeTime(delta: Long) {
        val used = min(remaining, delta)
        val countdown = leadIn
        if (countdown == null) {
            phaseMillis += used
            cursor += used
        } else leadIn = countdown - used
        elapsed += used
    }
}

internal fun Long.secondsUp() = ((this + 999) / 1000).toInt()

// Take the shortest path across the angular seam, including at the top of the ring.
internal fun turnDelta(turn: Float, previous: Float): Float {
    val delta = turn - previous
    return delta - kotlin.math.round(delta)
}
