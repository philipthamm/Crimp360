package com.philipthamm.crimp360

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class TrainingJsonTest {
    private val exercise = Exercise(grip = Grip.OUTER_20, weight = -2.5, repetitions = 2, warmUp = 12)
    private val plan = Plan(name = "Original", exercises = listOf(exercise))
    private val history = Session(newId(), plan, 123, 13000, false, listOf(
        Interval(0, 1, 7000, Outcome.COMPLETE),
        Interval(0, 2, 500, Outcome.SKIPPED),
    ))
    private val library = Library(listOf(plan.copy(name = "Renamed")), listOf(history), plan.id)

    @Test
    fun bothBoardsRoundTripWithoutChangingOldGripIds() {
        val grips = Grip.selectable(BoardType.BLOCK)
        assertEquals((0..5).toList(), grips.map { it.position.blockPose })
        val mixed = plan.copy(exercises = listOf(exercise) + grips.map { grip ->
            exercise.copy(grip = grip, technique = grip.techniques.first(),
                fingers = if (grip.pinch) ALL_FINGERS or Digit.THUMB.bit else grip.defaultPocketFingers ?: ALL_FINGERS)
        })
        assertNull(mixed.issue())
        assertEquals(mixed, TrainingJson.decodeBackup(TrainingJson.encodePlan(mixed)).plans.single())
        val saved = library.copy(plans = listOf(mixed), history = listOf(history.copy(plan = mixed)))
        assertEquals(saved, TrainingJson.decodeLibrary(TrainingJson.encodeLibrary(saved)))
        assertEquals(BoardType.TRAINING, exercise.grip.board)
        assertFalse(gripsAllow(Grip.BLOCK_MONO, 3, Technique.OPEN))
        assertFalse(gripsAllow(Grip.BLOCK_DUO, 7, Technique.HALF))
        assertFalse(gripsAllow(Grip.PINCH_NARROW, ALL_FINGERS, Technique.PINCH))
        assertFalse(gripsAllow(Grip.PINCH_WIDE, 31, Technique.FULL))
        assertFalse(gripsAllow(Grip.OUTER_20, 31, Technique.PINCH))
    }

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
        assertEquals(6, Grip.selectable(BoardType.TRAINING).size)
        assertTrue(Grip.selectable(BoardType.TRAINING).none(Grip::inset))
    }

    @Test
    fun invalidAndOutOfRangeImportsAreRejectedWithoutMutatingData() {
        val valid = TrainingJson.encodePlan(plan)
        val wrongVersion = valid.replace("\"formatVersion\": 2", "\"formatVersion\": 3")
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

    @Test
    fun legacyBreaksAndRecordedRepetitionsSurviveMigrationAndExport() {
        val root = JSONObject(TrainingJson.encodeLibrary(library.copy(ongoing = history)))
            .put("formatVersion", 1)
        val saved = root.getJSONArray("history").getJSONObject(0)
        val ongoing = root.getJSONObject("ongoing")
        for (source in listOf(root.getJSONArray("plans").getJSONObject(0), saved.getJSONObject("plan"),
                ongoing.getJSONObject("plan"))) {
            source.getJSONArray("exercises").getJSONObject(0).put("sets", 2).put("setRest", 30)
        }
        for (session in listOf(saved, ongoing)) {
            session.getJSONArray("intervals").getJSONObject(0).put("set", 1)
            session.getJSONArray("intervals").getJSONObject(1).put("set", 2)
        }
        val converted = TrainingJson.decodeLibrary(root.toString())
        val migrated = converted.plans.single()
        assertEquals(4, migrated.exercises.single().repetitions)
        assertEquals(listOf(12, 7, 10, 7, 30, 7, 10, 7), migrated.steps().map { it.seconds })
        assertEquals(90L, migrated.duration)
        assertEquals(listOf(1, 4), converted.history.single().intervals.map { it.repetition })
        assertEquals(converted.ongoing, converted.history.single())
        val encoded = TrainingJson.encodeBackup(converted)
        for (key in listOf("\"sets\"", "\"setRest\"", "\"set\"")) assertFalse(encoded.contains(key))
        assertEquals(Backup(converted.plans, converted.history, false), TrainingJson.decodeBackup(encoded))
        assertEquals(converted, TrainingJson.decodeLibrary(TrainingJson.encodeLibrary(converted)))
    }
}
