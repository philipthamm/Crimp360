package com.philipthamm.crimp360

import org.junit.Assert.*
import org.junit.Test

class WorkoutTest {
    private val exercise = Exercise(hang = 4, rest = 2, repetitions = 2, warmUp = 5)
    private val plan = Plan(name = "Intervals", exercises = listOf(exercise))

    @Test
    fun switchingBoardsAndChangingSuspensionUsesExistingPreparationPhases() {
        val first = exercise.copy(warmUp = 3, repetitions = 1)
        val pocket = first.copy(grip = Grip.BLOCK_MONO, fingers = Digit.MIDDLE.bit)
        val pinch = first.copy(grip = Grip.PINCH_WIDE, technique = Technique.PINCH, fingers = 31)
        val workout = Workout(plan.copy(exercises = listOf(first, pocket, pinch)), 1, 0)
        listOf(3000L, 3500L, 7500L, 8000L).forEach { workout.tick(it) }
        assertTrue(workout.adjustingBoard)
        assertEquals("One finger up · two loops", workout.boardInstruction)
        listOf(11000L, 11500L).forEach { workout.tick(it) }
        assertFalse(workout.adjustingBoard)
        listOf(15500L, 16000L).forEach { workout.tick(it) }
        assertTrue(workout.adjustingBoard)
        assertEquals("Wide pinch · one loop", workout.boardInstruction)
    }

    @Test
    fun initialBoardCountdownUsesTwentySecondsWhenThePlanHasNoWarmUp() {
        val fallback = plan.copy(exercises = listOf(exercise.copy(warmUp = 0)))
        val workout = Workout(fallback, 1, 0)
        assertEquals(30L, fallback.duration)
        assertEquals(32000L, workout.workoutRemaining)
        assertEquals(20000L, workout.remaining)
        workout.tick(19999)
        assertTrue(workout.needsBoard)
        assertEquals("Flip to short edges", workout.displayedPhase)
        assertEquals(Phase.WARM_UP, workout.current.phase)
        assertEquals(1L, workout.remaining)
        assertEquals(19999L, workout.snapshot().elapsed)
        workout.tick(20000)
        workout.tick(20500)
        assertFalse(workout.needsBoard)
        assertEquals(Phase.HOLD, workout.current.phase)
        assertEquals(11500L, workout.workoutRemaining)
        assertEquals(20000L, workout.snapshot().elapsed)
    }

    @Test
    fun configuredBoardCountdownCountsOnceAndCanBeRevisited() {
        val workout = Workout(plan.copy(exercises = listOf(exercise.copy(warmUp = 12))), 1, 0)
        assertTrue(workout.needsBoard)
        assertEquals(Phase.WARM_UP, workout.current.phase)
        assertEquals(12000L, workout.remaining)
        assertEquals(24000L, workout.workoutRemaining)
        workout.tick(2250)
        assertTrue(workout.needsBoard)
        assertEquals(9750L, workout.remaining)
        assertEquals(21750L, workout.workoutRemaining)
        assertEquals(2250L, workout.snapshot().elapsed)
        workout.tick(12000)
        workout.tick(12500)
        assertEquals(Phase.HOLD, workout.current.phase)
        assertEquals(12500L, workout.workoutElapsed)
        assertEquals(12000L, workout.snapshot().elapsed)
        assertEquals(11500L, workout.workoutRemaining)
        assertTrue(workout.canBack)
        workout.previous(12500)
        assertEquals(Phase.WARM_UP, workout.current.phase)
        assertFalse(workout.needsBoard)
    }

    @Test
    fun firstWarmUpPlaysItsCountdownAndStartsTheHangWithoutConfirmation() {
        val warmUp = exercise.copy(warmUp = 3, repetitions = 1)
        val workout = Workout(plan.copy(exercises = listOf(warmUp)), 1, 0)
        val cues = mutableListOf<Int>()
        workout.playCountdown(cues::add)
        for (now in 1000L..3000L step 1000L) workout.tick(now, cues::add)
        assertEquals(listOf(3, 2, 1, 0), cues)
        assertTrue(workout.needsBoard)
        workout.tick(3500, cues::add)
        assertEquals(Phase.HOLD, workout.current.phase)
        assertTrue(workout.isHolding)
        assertFalse(workout.needsBoard)
        assertEquals(3000L, workout.snapshot().elapsed)
    }

    @Test
    fun nextStepBypassesInitialWarmUpWithALeadInBeforeTheFirstHang() {
        val workout = Workout(plan, 1, 0)
        assertTrue(workout.canNext)
        workout.next(1000)
        assertEquals(Phase.HOLD, workout.current.phase)
        assertFalse(workout.isHolding)
        assertTrue(workout.needsBoard)
        assertEquals(PREP_SECONDS * 1000L, workout.remaining)
        assertEquals(1000L, workout.snapshot().elapsed)
        assertTrue(workout.snapshot().intervals.isEmpty())
        val leadInEnd = 1000L + PREP_SECONDS * 1000L
        workout.tick(leadInEnd)
        workout.tick(leadInEnd + 500)
        assertTrue(workout.isHolding)
        assertFalse(workout.needsBoard)
    }

    @Test
    fun skippingDuringInitialWarmUpMovesToTheNextExerciseAndKeepsItPaused() {
        val next = exercise.copy(grip = Grip.OUTER_30, warmUp = 7)
        val workout = Workout(plan.copy(exercises = listOf(exercise.copy(warmUp = 0), next)), 1, 0)
        workout.pause(1000)
        assertTrue(workout.canSkip)
        assertTrue(workout.skipsExercise)
        workout.skip(2000)
        assertEquals(1, workout.current.exercise)
        assertEquals(Phase.WARM_UP, workout.current.phase)
        assertEquals(7000L, workout.remaining)
        assertTrue(workout.needsBoard)
        assertTrue(workout.isPaused)
        assertFalse(workout.skipsExercise)
        val session = workout.snapshot()
        assertEquals(1000L, session.elapsed)
        assertEquals(listOf(1, 2), session.intervals.map { it.repetition })
        assertTrue(session.intervals.all { it.exercise == 0 && it.millis == 0L && it.outcome == Outcome.SKIPPED })
        workout.resume(2000)
        workout.tick(9000)
        workout.tick(9500)
        assertTrue(workout.isHolding)
        assertFalse(workout.needsBoard)
    }

    @Test
    fun completingPreparationLeadsToBothRepetitions() {
        val workout = Workout(plan, 1, 1000)
        assertEquals(Phase.WARM_UP, workout.current.phase)
        assertEquals(0f, workout.phaseProgress, 0f)
        workout.tick(3500)
        assertEquals(0.5f, workout.phaseProgress, 0f)
        workout.tick(6000)
        assertEquals(Phase.WARM_UP, workout.current.phase)
        assertEquals(0L, workout.remaining)
        assertEquals(1f, workout.phaseProgress, 0f)
        workout.tick(6499)
        assertEquals(Phase.WARM_UP, workout.current.phase)
        workout.tick(6500)
        assertEquals(Phase.HOLD, workout.current.phase)
        workout.tick(10500)
        workout.tick(11000)
        assertEquals(Phase.REST, workout.current.phase)
        assertEquals(2, workout.current.repetition)
        workout.tick(13000)
        workout.tick(13500)
        workout.tick(17500)
        assertFalse(workout.finished)
        workout.tick(18000)
        assertTrue(workout.finished)
        assertEquals(2, workout.snapshot().completed)
        assertEquals(8000L, workout.snapshot().holdMillis)
        assertEquals(15000L, workout.snapshot().elapsed)
    }

    @Test
    fun interruptionsPauseAnActiveHangAndResetItsTime() {
        val workout = Workout(plan, 1, 0)
        workout.tick(5000)
        workout.tick(5500)
        workout.tick(7300)
        workout.pause(7400, interrupted = true)
        workout.tick(30000)
        assertTrue(workout.isPaused)
        assertEquals(4000L, workout.remaining)
        assertEquals(Outcome.ABORTED, workout.snapshot().intervals.single().outcome)
        workout.resume(30000)
        assertEquals("Resume in", workout.displayedPhase)
        workout.tick(35000)
        assertEquals("Resume in", workout.displayedPhase)
        assertEquals(0L, workout.remaining)
        workout.tick(35500)
        assertEquals(4000L, workout.remaining)
        workout.tick(39500)
        assertEquals(Outcome.COMPLETE, workout.snapshot().intervals.single().outcome)
    }

    @Test
    fun pauseSkipAndBackKeepStepAndResultInSync() {
        val workout = Workout(plan, 1, 0)
        workout.tick(5000)
        workout.tick(5500)
        workout.tick(6500)
        workout.pause(6500)
        assertEquals(3000L, workout.remaining)
        workout.tick(10000)
        assertEquals(3000L, workout.remaining)
        workout.skip(10000)
        assertEquals(Phase.REST, workout.current.phase)
        assertEquals(1, workout.snapshot().skipped)
        workout.previous(10000)
        assertEquals(Phase.HOLD, workout.current.phase)
        assertEquals(1, workout.current.repetition)
        workout.resume(11000)
        workout.tick(16000)
        workout.tick(16500)
        workout.tick(20500)
        assertEquals(1, workout.snapshot().completed)
        assertEquals(0, workout.snapshot().skipped)
        workout.stop(21500)
        assertFalse(workout.snapshot().finished)
    }

    @Test
    fun customWarmUpsAndDefaultCountdownAllowBoardChangesInBothDirections() {
        val short = exercise.copy(repetitions = 1, warmUp = 0)
        val deep = short.copy(grip = Grip.OUTER_30, warmUp = 7)
        val varied = plan.copy(exercises = listOf(short.copy(warmUp = 3), deep, short))
        assertEquals(27L, varied.duration)
        val workout = Workout(varied, 1, 0)
        assertEquals(Phase.WARM_UP, workout.current.phase)
        assertEquals(3000L, workout.remaining)
        assertFalse(workout.adjustingBoard)
        listOf(3000L, 3500L, 7500L, 8000L).forEach { workout.tick(it) }
        assertFalse(workout.needsBoard)
        assertTrue(workout.adjustingBoard)
        assertEquals(Position.DEEP, workout.exercise.grip.position)
        assertEquals(Phase.WARM_UP, workout.current.phase)
        assertEquals("Flip to deep edges", workout.displayedPhase)
        assertEquals(7000L, workout.remaining)
        workout.tick(15000)
        assertTrue(workout.adjustingBoard)
        workout.tick(15500)
        assertEquals(Phase.HOLD, workout.current.phase)
        assertFalse(workout.adjustingBoard)
        workout.tick(19500)
        workout.tick(20000)
        assertFalse(workout.needsBoard)
        assertTrue(workout.adjustingBoard)
        assertEquals(Position.SHORT, workout.exercise.grip.position)
        assertEquals(Phase.TRANSITION, workout.current.phase)
        assertEquals("Next exercise", workout.displayedPhase)
        assertEquals(5000L, workout.remaining)
        listOf(25000L, 25500L, 29500L, 30000L).forEach { workout.tick(it) }
        assertFalse(workout.adjustingBoard)
        assertTrue(workout.finished)
        assertEquals(3, workout.completed)
        assertEquals(varied.duration * 1000, workout.snapshot().elapsed)
    }

    @Test
    fun steppingBackAcrossABoardChangeUsesTheResumeCountdown() {
        val short = exercise.copy(repetitions = 1)
        val deep = short.copy(grip = Grip.OUTER_30)
        val workout = Workout(plan.copy(exercises = listOf(short, deep)), 1, 0)
        listOf(5000L, 5500L, 9500L, 10000L, 15000L, 15500L).forEach { workout.tick(it) }
        assertFalse(workout.adjustingBoard)
        workout.previous(17500)
        workout.previous(17500)
        assertEquals(Position.SHORT, workout.exercise.grip.position)
        assertEquals(Phase.HOLD, workout.current.phase)
        assertFalse(workout.needsBoard)
        assertTrue(workout.adjustingBoard)
        assertTrue(workout.isPaused)
        assertEquals("Resume in", workout.displayedPhase)
        workout.resume(18000)
        workout.tick(23000)
        workout.tick(23500)
        assertFalse(workout.adjustingBoard)
        assertTrue(workout.isHolding)
    }

    @Test
    fun countdownCuesPlayAtThreeTwoOneAndZero() {
        val workout = Workout(plan, 1, 0)
        val cues = mutableListOf<Int>()
        (1..5).forEach { workout.tick(it * 1000L, cues::add) }
        assertEquals(listOf(3, 2, 1, 0), cues)
        cues.clear()
        workout.tick(5499, cues::add)
        assertTrue(cues.isEmpty())
        assertEquals(Phase.WARM_UP, workout.current.phase)
        workout.tick(5500, cues::add)
        assertEquals(Phase.HOLD, workout.current.phase)
        assertEquals(5000L, workout.snapshot().elapsed)
        (1..4).forEach { workout.tick(5500L + it * 1000L, cues::add) }
        assertEquals(listOf(3, 2, 1, 0), cues)
        workout.tick(10000, cues::add)
        workout.tick(10050, cues::add)
        assertEquals(2, cues.last())
    }

    @Test
    fun eligibleMidpointsFireOnceAcrossPauses() {
        val longTimers = plan.copy(exercises = listOf(exercise.copy(warmUp = 10, hang = 10, rest = 10)))
        val workout = Workout(longTimers, 1, 0)
        val phases = mutableListOf<String>()
        fun tick(now: Long) = workout.tick(now, midpoint = { phases.add(workout.displayedPhase) })

        tick(4999)
        assertTrue(phases.isEmpty())
        tick(5000)
        workout.pause(5000)
        tick(10000)
        workout.resume(10000)
        tick(15000)
        tick(15500)
        tick(20500)
        workout.pause(20500)
        workout.resume(22000)
        tick(24500)
        tick(27000)
        tick(27500)
        tick(32500)
        tick(33000)
        tick(38000)
        tick(39000)
        assertEquals(listOf("Flip to short edges", "Hang", "Rest"), phases)
    }

    @Test
    fun midpointYieldsToTheFinalCountdownWithinOneSecond() {
        for (duration in 3..10) {
            val workout = Workout(plan.copy(exercises = listOf(exercise.copy(warmUp = duration))), 1, 0)
            val countdown = mutableListOf<Int>()
            val midpoints = mutableListOf<Long>()
            for (now in 500L..(duration * 1000L) step 500L) {
                workout.tick(now, cue = countdown::add) { midpoints.add(now) }
            }
            assertEquals("Duration $duration", listOf(3, 2, 1, 0), countdown)
            assertEquals("Duration $duration",
                if (duration > 8) listOf(duration * 500L) else emptyList<Long>(), midpoints)
        }
    }

    @Test
    fun shortIntervalsCueTheirFirstSecondAsSoonAsTheyStart() {
        val short = exercise.copy(warmUp = 3, hang = 3, rest = 2, repetitions = 2)
        val workout = Workout(plan.copy(exercises = listOf(short)), 1, 0)
        val cues = mutableListOf<Int>()
        val midpoint = { fail("Midpoint shares the final countdown soon after the interval begins") }
        workout.playCountdown(cues::add)
        assertEquals(listOf(3), cues)

        for (now in 1000L..3000L step 1000L) workout.tick(now, cues::add, midpoint)
        assertEquals(listOf(3, 2, 1, 0), cues)
        workout.tick(3500, cues::add, midpoint)
        assertEquals(Phase.HOLD, workout.current.phase)
        assertEquals(3, cues.last())
        for (now in 4500L..6500L step 1000L) workout.tick(now, cues::add, midpoint)
        workout.tick(7000, cues::add, midpoint)
        assertEquals(Phase.REST, workout.current.phase)
        assertEquals(listOf(3, 2, 1, 0, 3, 2, 1, 0, 2), cues)
        workout.tick(8000, cues::add, midpoint)
        workout.tick(9000, cues::add, midpoint)
        assertEquals(listOf(2, 1, 0), cues.takeLast(3))
    }

    @Test
    fun workoutTotalsIncludeSetupAndZeroAndRecalculateAfterSkipping() {
        val workout = Workout(plan, 1, 0)
        assertEquals(17000L, workout.workoutRemaining)
        workout.tick(2500)
        assertEquals(2500L, workout.workoutElapsed)
        assertEquals(14500L, workout.workoutRemaining)
        workout.tick(5000)
        workout.tick(5250)
        assertEquals(5250L, workout.workoutElapsed)
        assertEquals(11750L, workout.workoutRemaining)
        workout.tick(5500)
        workout.pause(6000)
        workout.tick(12000)
        assertEquals(6000L, workout.workoutElapsed)
        assertEquals(11000L, workout.workoutRemaining)
        workout.skip(12000)
        assertEquals(6000L, workout.workoutElapsed)
        assertEquals(7000L, workout.workoutRemaining)
        assertEquals(5500L, workout.snapshot().elapsed)
    }

    @Test
    fun skippingLastHangFinishesThePlanAndKeepsSkippedResults() {
        val workout = Workout(plan, 1, 0)
        workout.tick(5000)
        workout.tick(5500)
        workout.skip(6500)
        assertFalse(workout.finished)
        workout.skip(7500)
        assertTrue(workout.finished)
        assertTrue(workout.snapshot().finished)
        assertEquals(2, workout.snapshot().skipped)
        assertEquals(0, workout.snapshot().completed)
    }

    @Test
    fun timelineTracksThePlannedDurationAcrossPausesAndNavigation() {
        val workout = Workout(plan, 1, 0)
        assertEquals(5f / 15, workout.segmentEnd(0), .0001f)
        assertEquals(9f / 15, workout.segmentEnd(1), .0001f)
        workout.tick(5000)
        workout.tick(5500)
        workout.pause(6500)
        workout.tick(9000)
        assertEquals(6f / 15, workout.timelineProgress, .0001f)
        workout.skip(9000)
        assertEquals(9f / 15, workout.timelineProgress, .0001f)
        workout.previous(9000)
        assertEquals(5f / 15, workout.timelineProgress, .0001f)
        assertEquals(.02f, turnDelta(.01f, .99f), .0001f)
        assertEquals(-.02f, turnDelta(.99f, .01f), .0001f)
    }

    @Test
    fun draggingChangesOnlyTheCurrentCountdownAndHistoryUsesRealTime() {
        for (progress in listOf(0f, .75f, 1f)) {
            val workout = Workout(plan, 1, 0)
            workout.tick(5000)
            workout.tick(5500)
            workout.tick(7500)
            workout.previewSeek(progress)
            workout.tick(15000)
            val left = (4000 * (1f - progress)).toLong()
            assertEquals(left, workout.remaining)
            assertEquals(7500L + left, workout.workoutRemaining)
            assertEquals(7500L, workout.workoutElapsed)
            workout.finishSeek(15000)
            workout.tick(15000 + left.coerceAtLeast(1))
            val session = workout.snapshot()
            assertEquals(2000L + left, session.holdMillis)
            val library = Library(listOf(plan), listOf(session))
            assertEquals(library, TrainingJson.decodeLibrary(TrainingJson.encodeLibrary(library)))
            workout.tick(15501 + left)
            assertEquals(Phase.REST, workout.current.phase)
            assertEquals(2000L, workout.remaining)
            assertEquals(4, workout.exercise.hang)
        }
    }

    @Test
    fun cancelledDragRestoresTimeAndPausedDragDoesNotResume() {
        val workout = Workout(plan, 1, 0)
        workout.tick(1000)
        workout.previewSeek(.9f)
        workout.finishSeek(3000, cancel = true)
        assertEquals(4000L, workout.remaining)
        workout.pause(3000)
        workout.previewSeek(.4f)
        workout.finishSeek(4000)
        workout.tick(6000)
        assertTrue(workout.isPaused)
        assertEquals(3000L, workout.remaining)
        workout.resume(6000)
        val cues = mutableListOf<Int>()
        workout.playCountdown(cues::add)
        workout.tick(7000, cues::add)
        assertEquals(listOf(3, 2), cues)
    }
}
