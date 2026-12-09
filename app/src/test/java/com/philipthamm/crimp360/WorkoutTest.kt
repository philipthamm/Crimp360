package com.philipthamm.crimp360

import org.junit.Assert.*
import org.junit.Test

class WorkoutTest {
    private val exercise = Exercise(hang = 4, rest = 2, repetitions = 2, sets = 1)
    private val plan = Plan(name = "Intervals", exercises = listOf(exercise))

    @Test
    fun automaticFlowWaitsForBoardThenCompletesBothRepetitions() {
        val workout = Workout(plan, 1, 0)
        workout.tick(9000)
        assertTrue(workout.needsBoard)
        assertEquals(Phase.CHANGE, workout.current.phase)
        workout.confirmBoard(9000)
        assertEquals(Phase.PREPARE, workout.current.phase)
        assertEquals(0f, workout.phaseProgress, 0f)
        workout.tick(11500)
        assertEquals(0.5f, workout.phaseProgress, 0f)
        workout.tick(14000)
        assertEquals(Phase.PREPARE, workout.current.phase)
        assertEquals(0L, workout.remaining)
        assertEquals(1f, workout.phaseProgress, 0f)
        workout.tick(14999)
        assertEquals(Phase.PREPARE, workout.current.phase)
        workout.tick(15000)
        assertEquals(Phase.HOLD, workout.current.phase)
        workout.tick(19000)
        workout.tick(20000)
        assertEquals(Phase.REST, workout.current.phase)
        assertEquals(2, workout.current.repetition)
        workout.tick(22000)
        workout.tick(23000)
        workout.tick(27000)
        assertFalse(workout.finished)
        workout.tick(28000)
        assertTrue(workout.finished)
        assertEquals(2, workout.snapshot().completed)
        assertEquals(8000L, workout.snapshot().holdMillis)
        assertEquals(15000L, workout.snapshot().elapsed)
    }

    @Test
    fun interruptionsPauseAnActiveHangAndResetItsTime() {
        val workout = Workout(plan, 1, 0)
        workout.confirmBoard(0)
        workout.tick(5000)
        workout.tick(6000)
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
        workout.tick(36000)
        assertEquals(4000L, workout.remaining)
        workout.tick(40000)
        assertEquals(Outcome.COMPLETE, workout.snapshot().intervals.single().outcome)
    }

    @Test
    fun pauseSkipAndBackKeepStepAndResultInSync() {
        val workout = Workout(plan, 1, 0)
        workout.confirmBoard(0)
        workout.next(1000)
        workout.tick(6000)
        workout.tick(7000)
        workout.tick(8000)
        workout.pause(8000)
        assertEquals(3000L, workout.remaining)
        workout.tick(10000)
        assertEquals(3000L, workout.remaining)
        workout.skipHang(10000)
        assertEquals(Phase.REST, workout.current.phase)
        assertEquals(1, workout.snapshot().skipped)
        workout.previous(10000)
        assertEquals(Phase.HOLD, workout.current.phase)
        assertEquals(1, workout.current.repetition)
        workout.resume(11000)
        workout.tick(16000)
        workout.tick(17000)
        workout.tick(21000)
        assertEquals(1, workout.snapshot().completed)
        assertEquals(0, workout.snapshot().skipped)
        workout.stop(21500)
        assertFalse(workout.snapshot().finished)
    }

    @Test
    fun customWarmUpsAndDefaultCountdownAllowBoardChangesInBothDirections() {
        val short = exercise.copy(repetitions = 1)
        val deep = short.copy(grip = Grip.OUTER_30, warmUp = 7)
        val varied = plan.copy(exercises = listOf(short.copy(warmUp = 3), deep, short))
        assertEquals(27L, varied.duration)
        val workout = Workout(varied, 1, 0)
        workout.confirmBoard(0)
        assertEquals(Phase.WARM_UP, workout.current.phase)
        assertEquals(3000L, workout.remaining)
        assertFalse(workout.adjustingBoard)
        listOf(3000L, 4000L, 8000L, 9000L).forEach { workout.tick(it) }
        assertFalse(workout.needsBoard)
        assertTrue(workout.adjustingBoard)
        assertEquals(Position.DEEP, workout.exercise.grip.position)
        assertEquals(Phase.WARM_UP, workout.current.phase)
        assertEquals(7000L, workout.remaining)
        workout.tick(16000)
        assertTrue(workout.adjustingBoard)
        workout.tick(17000)
        assertEquals(Phase.HOLD, workout.current.phase)
        assertFalse(workout.adjustingBoard)
        workout.tick(21000)
        workout.tick(22000)
        assertFalse(workout.needsBoard)
        assertTrue(workout.adjustingBoard)
        assertEquals(Position.SHORT, workout.exercise.grip.position)
        assertEquals(Phase.TRANSITION, workout.current.phase)
        assertEquals(5000L, workout.remaining)
        listOf(27000L, 28000L, 32000L, 33000L).forEach { workout.tick(it) }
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
        workout.confirmBoard(0)
        listOf(5000L, 6000L, 10000L, 11000L, 16000L, 17000L).forEach { workout.tick(it) }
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
        workout.tick(24000)
        assertFalse(workout.adjustingBoard)
        assertTrue(workout.isHolding)
    }

    @Test
    fun countdownCuesPlayAtThreeTwoOneAndZero() {
        val workout = Workout(plan, 1, 0)
        workout.confirmBoard(0)
        val cues = mutableListOf<Int>()
        (1..5).forEach { workout.tick(it * 1000L, cues::add) }
        assertEquals(listOf(3, 2, 1, 0), cues)
        cues.clear()
        workout.tick(6000, cues::add)
        (7..10).forEach { workout.tick(it * 1000L, cues::add) }
        assertEquals(listOf(3, 2, 1, 0), cues)
        workout.tick(11000, cues::add)
        workout.tick(11075, cues::add)
        assertEquals(2, cues.last())
    }
}
