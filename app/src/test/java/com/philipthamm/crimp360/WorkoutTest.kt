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
        workout.tick(14000)
        assertEquals(Phase.HOLD, workout.current.phase)
        workout.tick(18000)
        assertEquals(Phase.REST, workout.current.phase)
        assertEquals(2, workout.current.repetition)
        workout.tick(20000)
        workout.tick(24000)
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
        workout.tick(6300)
        workout.pause(6400, interrupted = true)
        workout.tick(30000)
        assertTrue(workout.isPaused)
        assertEquals(4000L, workout.remaining)
        assertEquals(Outcome.ABORTED, workout.snapshot().intervals.single().outcome)
        workout.resume(30000)
        assertEquals("Resume in", workout.displayedPhase)
        workout.tick(35000)
        assertEquals(4000L, workout.remaining)
        workout.tick(39000)
        assertEquals(Outcome.COMPLETE, workout.snapshot().intervals.single().outcome)
    }

    @Test
    fun pauseSkipAndBackKeepStepAndResultInSync() {
        val workout = Workout(plan, 1, 0)
        workout.confirmBoard(0)
        workout.next(1000)
        workout.tick(6000)
        workout.tick(7000)
        workout.pause(7000)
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
        workout.tick(20000)
        assertEquals(1, workout.snapshot().completed)
        assertEquals(0, workout.snapshot().skipped)
        workout.stop(21000)
        assertFalse(workout.snapshot().finished)
    }

    @Test
    fun changingBoardOrientationRequiresConfirmationInBothDirections() {
        val deep = exercise.copy(grip = Grip.OUTER_30, repetitions = 1)
        val workout = Workout(plan.copy(exercises = listOf(exercise.copy(repetitions = 1), deep)), 1, 0)
        workout.confirmBoard(0)
        workout.tick(5000)
        workout.tick(9000)
        assertTrue(workout.needsBoard)
        assertEquals(Position.DEEP, workout.exercise.grip.position)
        workout.confirmBoard(10000)
        assertEquals(Phase.TRANSITION, workout.current.phase)
        workout.previous(11000)
        assertTrue(workout.needsBoard)
        assertEquals(Position.SHORT, workout.exercise.grip.position)
        assertEquals(Phase.HOLD, workout.current.phase)
        workout.confirmBoard(12000)
        assertTrue(workout.isPaused)
        assertEquals("Resume in", workout.displayedPhase)
    }

    @Test
    fun countdownCuesPlayAtThreeTwoOneAndZero() {
        val workout = Workout(plan, 1, 0)
        workout.confirmBoard(0)
        val cues = mutableListOf<Int>()
        (1..5).forEach { workout.tick(it * 1000L, cues::add) }
        assertEquals(listOf(3, 2, 1, 0), cues)
        cues.clear()
        (6..9).forEach { workout.tick(it * 1000L, cues::add) }
        assertEquals(listOf(3, 2, 1, 0), cues)
    }
}
