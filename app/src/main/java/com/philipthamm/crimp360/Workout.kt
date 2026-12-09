package com.philipthamm.crimp360

import kotlin.math.min

internal enum class Phase(val label: String) {
    PREPARE("Get ready"), HOLD("Hang"), REST("Rest"), SET_REST("Set rest"),
    TRANSITION("Next exercise"), CHANGE("Set the board");
}

internal data class Step(val phase: Phase, val seconds: Int, val exercise: Int, val set: Int, val repetition: Int)

internal fun Plan.steps(): List<Step> = buildList {
    var position: Position? = null
    exercises.forEachIndexed { index, exercise ->
        if (position != exercise.grip.position) {
            add(Step(Phase.CHANGE, 0, index, 1, 1))
            position = exercise.grip.position
        }
        add(Step(if (index == 0) Phase.PREPARE else Phase.TRANSITION, PREP_SECONDS, index, 1, 1))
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
    private val holdIndices = steps.indices.filter { steps[it].phase == Phase.HOLD }
    private val results = linkedMapOf<Int, Interval>()
    private val id = newId()
    private var index = 0
    private var elapsed = 0L
    private var lastTime = now
    private var phaseMillis = 0L
    private var leadIn = 0L
    private var paused = false
    private var board: Position? = null
    var finished = false
        private set
    var aborted = false
        private set

    val current get() = steps[index]
    val exercise get() = plan.exercises[current.exercise]
    val remaining get() = if (leadIn > 0) leadIn else current.seconds * 1000L - phaseMillis
    val displayedPhase get() = if (leadIn > 0) "Resume in" else current.phase.label
    val needsBoard get() = board != exercise.grip.position
    val isPaused get() = paused
    val isHolding get() = current.phase == Phase.HOLD && leadIn == 0L
    val completed get() = results.values.count { it.outcome == Outcome.COMPLETE }
    val totalHolds get() = holdIndices.size
    val canBack get() = index > 0
    val canSkip get() = holdIndices.any { it >= index }
    val progress get() = if (finished && !aborted) 100 else index * 100 / steps.size

    fun tick(now: Long, cue: (Int) -> Unit = {}) {
        val delta = (now - lastTime).coerceAtLeast(0)
        lastTime = now
        if (finished || paused || needsBoard || delta == 0L) return
        val before = remaining.secondsUp()
        if (leadIn > 0) {
            val used = min(leadIn, delta)
            elapsed += used
            leadIn -= used
            cueCrossing(before, leadIn.secondsUp(), cue)
            return
        }
        val used = min(remaining, delta)
        phaseMillis += used
        elapsed += used
        val after = remaining.secondsUp()
        cueCrossing(before, after, cue)
        if (after > 0) return
        if (current.phase == Phase.HOLD) record(index, Outcome.COMPLETE, phaseMillis)
        move(index + 1)
    }

    fun confirmBoard(now: Long) {
        if (finished || !needsBoard) return
        board = exercise.grip.position
        lastTime = now
        if (current.phase == Phase.CHANGE) move(index + 1)
        if (current.phase == Phase.HOLD) leadIn = PREP_SECONDS * 1000L
    }

    fun pause(now: Long, interrupted: Boolean = false) {
        if (finished) return
        if (!paused && !needsBoard) {
            val delta = (now - lastTime).coerceAtLeast(0)
            if (leadIn > 0) {
                val used = min(leadIn, delta)
                elapsed += used
                leadIn -= used
            } else {
                val used = min(remaining, delta)
                elapsed += used
                phaseMillis += used
            }
        }
        if (interrupted && isHolding) {
            if (phaseMillis > 0) record(index, Outcome.ABORTED, phaseMillis)
            phaseMillis = 0
        }
        lastTime = now
        paused = true
    }

    fun resume(now: Long) {
        if (finished || !paused || needsBoard) return
        if (current.phase == Phase.HOLD) leadIn = PREP_SECONDS * 1000L
        lastTime = now
        paused = false
    }

    fun previous(now: Long) {
        if (finished || !canBack) return
        pause(now)
        if (current.phase == Phase.HOLD && phaseMillis > 0) record(index, Outcome.ABORTED, phaseMillis)
        val prior = (index - 1 downTo 0).firstOrNull { steps[it].phase != Phase.CHANGE } ?: 0
        move(prior, forward = false)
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

    private fun move(target: Int, forward: Boolean = true) {
        phaseMillis = 0
        leadIn = 0
        if (target >= steps.size) {
            finished = true
            return
        }
        index = target
        if (forward && current.phase == Phase.CHANGE && !needsBoard) index++
    }

    private fun leadInIfHolding() {
        if (!finished && current.phase == Phase.HOLD) leadIn = PREP_SECONDS * 1000L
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

    private fun cueCrossing(before: Int, after: Int, cue: (Int) -> Unit) {
        if (after < before && after in 0..3) cue(after)
    }
}

internal fun Long.secondsUp() = ((this + 999) / 1000).toInt()
