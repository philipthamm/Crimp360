package com.philipthamm.crimp360

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class TrainingJsonTest {
    private val exercise = Exercise(grip = Grip.OUTER_20, weight = -2.5, sets = 1, repetitions = 2, warmUp = 12)
    private val plan = Plan(name = "Original", exercises = listOf(exercise))
    private val history = Session(newId(), plan, 123, 13000, false, listOf(
        Interval(0, 1, 1, 7000, Outcome.COMPLETE),
        Interval(0, 1, 2, 500, Outcome.SKIPPED),
    ))
    private val library = Library(listOf(plan.copy(name = "Renamed")), listOf(history), plan.id)

    @Test
    fun planAndBackupRoundTripWithIndependentSnapshots() {
        assertEquals(Backup(listOf(plan), emptyList(), true), TrainingJson.decodeBackup(TrainingJson.encodePlan(plan)))
        val backup = TrainingJson.decodeBackup(TrainingJson.encodeBackup(library))
        assertEquals(library.plans, backup.plans)
        assertEquals("Original", backup.history.single().plan.name)
        assertEquals(library.copy(lastPlan = null), mergeBackup(Library(emptyList()), backup, false).library)
        assertEquals(library, TrainingJson.decodeLibrary(TrainingJson.encodeLibrary(library)))
    }

    @Test
    fun olderPlansUseTheDefaultCountdown() {
        val oldPlan = JSONObject(TrainingJson.encodePlan(plan))
        oldPlan.getJSONObject("plan").getJSONArray("exercises").getJSONObject(0).remove("warmUp")
        val oldExercise = TrainingJson.decodeBackup(oldPlan.toString()).plans.single().exercises.single()
        assertEquals(0, oldExercise.warmUp)
        assertEquals(20, oldExercise.preparationSeconds(first = true))
        assertEquals(PREP_SECONDS, oldExercise.preparationSeconds(first = false))
    }

    @Test
    fun legacyPlansAtTheDurationLimitRemainReadable() {
        val longPlan = plan.copy(exercises = listOf(
            exercise.copy(hang = 599, repetitions = 24, rest = 0, warmUp = 0),
            exercise.copy(hang = 13, repetitions = 1, warmUp = 0),
        ))
        assertEquals(MAX_PLAN_SECONDS + 14L, longPlan.duration)
        assertEquals(listOf(longPlan), TrainingJson.decodeBackup(TrainingJson.encodePlan(longPlan)).plans)
    }

    @Test
    fun legacyInsetsUseTheMatchingPocketInPlansAndStayIntactInHistory() {
        val oldPlan = plan.copy(exercises = listOf(Grip.INSET_30_SHORT, Grip.INSET_30_DEEP).map { grip ->
            exercise.copy(grip = grip, fingers = Digit.MIDDLE.bit)
        })
        val oldHistory = history.copy(plan = oldPlan)
        val oldLibrary = Library(listOf(oldPlan), listOf(oldHistory), oldPlan.id, oldHistory)
        val updated = oldPlan.copy(exercises = oldPlan.exercises.zip(listOf(Grip.POCKET_25_SHORT, Grip.POCKET_25_DEEP))
            .map { (exercise, pocket) -> exercise.copy(grip = pocket) })

        assertEquals(listOf(updated), TrainingJson.decodeBackup(TrainingJson.encodePlan(oldPlan)).plans)
        assertEquals(Backup(listOf(updated), listOf(oldHistory), false),
            TrainingJson.decodeBackup(TrainingJson.encodeBackup(oldLibrary)))
        assertEquals(oldLibrary.copy(plans = listOf(updated)),
            TrainingJson.decodeLibrary(TrainingJson.encodeLibrary(oldLibrary)))
        assertEquals(6, Grip.selectable.size)
        assertTrue(Grip.selectable.none(Grip::inset))
    }

    @Test
    fun invalidAndOutOfRangeImportsAreRejectedWithoutMutatingData() {
        val valid = TrainingJson.encodePlan(plan)
        val wrongVersion = valid.replace("\"formatVersion\": 1", "\"formatVersion\": 2")
        val invalidGrip = valid.replace("OUTER_20", "CENTER_22")
        val wrongType = valid.replace("\"fingers\": 15", "\"fingers\": \"15\"")
        val nonInteger = valid.replace("\"hang\": 7", "\"hang\": 7.2")
        val invalidWarmUp = valid.replace("\"warmUp\": 12", "\"warmUp\": 1801")
        listOf(wrongVersion, invalidGrip, wrongType, nonInteger, invalidWarmUp, valid + "{}", "{").forEach {
            assertTrue(runCatching { TrainingJson.decodeBackup(it) }.isFailure)
        }
        assertEquals("Renamed", library.plans.single().name)
    }

    @Test
    fun importDistinguishesDuplicatesFromConflictsAndCanKeepBoth() {
        val backup = Backup(listOf(plan), listOf(history), false)
        val copy = mergeBackup(library, backup, replace = false)
        assertEquals("Renamed", copy.library.plans.first().name)
        val imported = copy.library.plans.single { it.name == "Original" }
        assertNotEquals(plan.id, imported.id)
        assertEquals(imported.id, copy.library.history.last().plan.id)
        assertEquals(0, mergeBackup(copy.library, backup, replace = false).added)
        val replacing = mergeBackup(library, backup, replace = true)
        assertEquals(plan, replacing.library.plans.single())
        assertEquals(history, replacing.library.history.single())
        assertEquals(0, mergeBackup(replacing.library, backup, replace = false).added)
    }

    @Test
    fun gripCapacityAndTechniqueAreValidated() {
        assertTrue(gripsAllow(Grip.OUTER_20, ALL_FINGERS or Digit.THUMB.bit, Technique.FULL))
        assertFalse(gripsAllow(Grip.OUTER_20, ALL_FINGERS, Technique.FULL))
        assertFalse(gripsAllow(Grip.CENTER_22, ALL_FINGERS, Technique.OPEN))
        assertTrue(gripsAllow(Grip.INSET_30_SHORT, Digit.MIDDLE.bit, Technique.OPEN))
        assertFalse(gripsAllow(Grip.INSET_30_SHORT, Digit.MIDDLE.bit, Technique.HALF))
        assertFalse(gripsAllow(Grip.OUTER_20, Digit.INDEX.bit or Digit.LITTLE.bit, Technique.OPEN))
    }
}
