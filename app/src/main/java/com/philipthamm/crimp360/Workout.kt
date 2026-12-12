package com.philipthamm.crimp360

import java.util.Locale
import kotlin.math.min

private const val BOARD_SETUP_SECONDS = 10
private const val FINAL_COUNTDOWN_SECONDS = 3
private const val MIDPOINT_CLEARANCE_MILLIS = (FINAL_COUNTDOWN_SECONDS + 1) * 1000L
private const val ZERO_HOLD_MILLIS = 500L

internal enum class Phase(val label: String) {
    PREPARE("Get ready"), HOLD("Hang"), REST("Rest"), SET_REST("Set rest"),
    TRANSITION("Next exercise"), WARM_UP("Warm-up"), CHANGE("Board setup");
}

internal data class Step(val phase: Phase, val seconds: Int, val exercise: Int, val set: Int, val repetition: Int)

internal fun Plan.steps(): List<Step> = buildList {
    if (exercises.firstOrNull()?.warmUp == 0) {
        add(Step(Phase.CHANGE, BOARD_SETUP_SECONDS, 0, 1, 1))
    }
    exercises.forEachIndexed { index, exercise ->
        val preparation = when {
            exercise.warmUp > 0 -> Phase.WARM_UP
            index == 0 -> Phase.PREPARE
            else -> Phase.TRANSITION
        }
        add(Step(preparation, exercise.preparationSeconds, index, 1, 1))
        for (set in 1..exercise.sets) {
            for (rep in 1..exercise.repetitions) {
                add(Step(Phase.HOLD, exercise.hang, index, set, rep))
                if (rep < exercise.repetitions && exercise.rest > 0) {
                    add(Step(Phase.REST, exercise.rest, index, set, rep + 1))
                }
            }
            if (set < exercise.sets && exercise.setRest > 0) {
                add(Step(Phase.SET_REST, exercise.setRest, index, set + 1, 1))
            }
        }
    }
}

internal class Workout(val plan: Plan, private val started: Long, now: Long) {
    private val steps = plan.steps()
    private val firstTrainingStep = if (steps.first().phase == Phase.CHANGE) 1 else 0
    private val timeAfterStep = LongArray(steps.size + 1).apply {
        for (i in steps.indices.reversed()) {
            val step = steps[i]
            this[i] = this[i + 1] + step.seconds * 1000L + if (step.phase == Phase.CHANGE) 0L else ZERO_HOLD_MILLIS
        }
    }
    private val holdIndices = steps.indices.filter { steps[it].phase == Phase.HOLD }
    private val results = linkedMapOf<Int, Interval>()
    private val id = newId()
    private var index = 0
    private var elapsed = 0L
    private var setupAndZeroTime = 0L
    private var lastTime = now
    private var phaseMillis = 0L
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
    val remaining get() = leadIn ?: (current.seconds * 1000L - phaseMillis)
    val workoutElapsed get() = elapsed + setupAndZeroTime
    val workoutRemaining: Long
        get() {
            if (finished) return 0L
            val later = timeAfterStep[index + 1]
            if (current.phase == Phase.CHANGE) return remaining + later
            val zeroHold = if (zeroRemaining > 0) zeroRemaining else ZERO_HOLD_MILLIS
            val pendingHang = if (leadIn != null) current.seconds * 1000L - phaseMillis + ZERO_HOLD_MILLIS else 0L
            return remaining + zeroHold + pendingHang + later
        }
    private val timerMillis get() = (if (leadIn == null) current.seconds else PREP_SECONDS) * 1000L
    val phaseProgress get() = 1f - remaining / timerMillis.toFloat()
    val displayedPhase get() = when {
        needsBoard -> boardInstruction
        leadIn != null -> "Resume in"
        else -> current.phase.label
    }
    val boardInstruction get() = "Flip to ${exercise.grip.position.label.lowercase(Locale.ROOT)}"
    val needsBoard get() = board == null
    val adjustingBoard get() = board != null && board != exercise.grip.position
    val isPaused get() = paused
    val isHolding get() = current.phase == Phase.HOLD && leadIn == null && zeroRemaining == 0L
    val completed get() = results.values.count { it.outcome == Outcome.COMPLETE }
    val totalHolds get() = holdIndices.size
    val canBack get() = index > firstTrainingStep
    val canSkip get() = holdIndices.any { it >= index }
    val progress get() = if (finished && !aborted) 100 else index * 100 / steps.size

    fun tick(now: Long, cue: (Int) -> Unit = {}, midpoint: () -> Unit = {}) {
        val delta = (now - lastTime).coerceAtLeast(0)
        lastTime = now
        if (finished || paused || delta == 0L) return
        if (zeroRemaining > 0) {
            if (lastCue != 0) {
                playCountdown(cue)
                return
            }
            val used = min(zeroRemaining, delta)
            zeroRemaining -= used
            setupAndZeroTime += used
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
        if (remaining <= timerMillis / 2 && (current.phase == Phase.CHANGE || remaining > MIDPOINT_CLEARANCE_MILLIS)) {
            if (leadIn != null) {
                if (!leadInMidpointPlayed) midpoint()
                leadInMidpointPlayed = true
            } else {
                if (!phaseMidpointPlayed) midpoint()
                phaseMidpointPlayed = true
            }
        }
        if (current.phase == Phase.CHANGE) {
            if (remaining == 0L) {
                confirmBoard(now)
                playCountdown(cue)
            }
            return
        }
        playCountdown(cue)
        if (remaining == 0L) {
            if (isHolding) record(index, Outcome.COMPLETE, phaseMillis)
            zeroRemaining = ZERO_HOLD_MILLIS
        }
    }

    fun playCountdown(cue: (Int) -> Unit) {
        if (finished || paused || current.phase == Phase.CHANGE) return
        val seconds = remaining.secondsUp()
        if (seconds in 0..FINAL_COUNTDOWN_SECONDS && seconds != lastCue) {
            lastCue = seconds
            cue(seconds)
        }
    }

    fun confirmBoard(now: Long) {
        if (finished || !needsBoard) return
        val standaloneSetup = current.phase == Phase.CHANGE
        if (standaloneSetup && !paused) consumeTime((now - lastTime).coerceAtLeast(0))
        board = exercise.grip.position
        if (!standaloneSetup) return
        paused = false
        lastTime = now
        move(index + 1)
    }

    fun pause(now: Long, interrupted: Boolean = false) {
        if (finished) return
        if (!paused && zeroRemaining == 0L) consumeTime((now - lastTime).coerceAtLeast(0))
        if (interrupted && isHolding) {
            if (phaseMillis > 0) record(index, Outcome.ABORTED, phaseMillis)
            phaseMillis = 0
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
        if (finished || needsBoard) return
        val wasPaused = paused
        pause(now)
        if (current.phase == Phase.HOLD) record(index, Outcome.SKIPPED, phaseMillis)
        move(index + 1)
        paused = wasPaused
        leadInIfHolding()
    }

    fun skipHang(now: Long) {
        if (finished || needsBoard) return
        val target = holdIndices.firstOrNull { it >= index } ?: return
        val wasPaused = paused
        pause(now)
        record(target, Outcome.SKIPPED, if (target == index) phaseMillis else 0)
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
        return Interval(step.exercise, step.set, step.repetition, millis, outcome)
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
        if (countdown == null) phaseMillis += used else leadIn = countdown - used
        if (current.phase == Phase.CHANGE) setupAndZeroTime += used else elapsed += used
    }
}

internal fun Long.secondsUp() = ((this + 999) / 1000).toInt()
