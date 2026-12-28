package com.philipthamm.crimp360

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

internal enum class BoardType(val label: String) {
    TRAINING("Training Board"), BLOCK("Grip Block"),
}

// The six indices correspond to the authored poses in the block GLB.
internal enum class Position(val label: String, val blockPose: Int? = null) {
    SHORT("Short edges"), DEEP("Deep edges"),
    BLOCK_DEEP("Deep edge up", 0), BLOCK_SHALLOW("Shallow edge up", 1),
    BLOCK_MONO("One finger up", 2), BLOCK_DUO("Two fingers up", 3),
    BLOCK_NARROW("Narrow pinch", 4), BLOCK_WIDE("Wide pinch", 5);

    val board get() = if (blockPose == null) BoardType.TRAINING else BoardType.BLOCK
}

internal enum class Grip(
    val label: String, val sizeMm: Int, val position: Position, val xMillimeters: Int,
    val capacity: Int, val inset: Boolean = false,
) {
    OUTER_20("Outer edge", 20, Position.SHORT, 144, 4),
    CENTER_22("Center edge", 22, Position.SHORT, 23, 2),
    POCKET_25_SHORT("Two-finger pocket", 25, Position.SHORT, 72, 2),
    INSET_30_SHORT("Pocket inset", 30, Position.SHORT, 61, 1, true),
    OUTER_30("Outer edge", 30, Position.DEEP, 144, 4),
    CENTER_32("Center edge", 32, Position.DEEP, 23, 2),
    POCKET_25_DEEP("Two-finger pocket", 25, Position.DEEP, 72, 2),
    INSET_30_DEEP("Pocket inset", 30, Position.DEEP, 61, 1, true),
    BLOCK_DEEP("Deep edge", 25, Position.BLOCK_DEEP, 0, 4),
    BLOCK_SHALLOW("Shallow edge", 15, Position.BLOCK_SHALLOW, 0, 4),
    BLOCK_MONO("One-finger pocket", 29, Position.BLOCK_MONO, 0, 1),
    BLOCK_DUO("Two-finger pocket", 25, Position.BLOCK_DUO, 0, 2),
    PINCH_NARROW("Narrow pinch", 101, Position.BLOCK_NARROW, 0, 4),
    PINCH_WIDE("Wide pinch", 138, Position.BLOCK_WIDE, 0, 4);

    val board get() = position.board
    val pinch get() = this == PINCH_NARROW || this == PINCH_WIDE
    val techniques get() = when {
        pinch -> listOf(Technique.PINCH)
        capacity == 1 -> listOf(Technique.OPEN)
        capacity == 2 -> listOf(Technique.OPEN, Technique.HALF)
        else -> listOf(Technique.OPEN, Technique.HALF, Technique.FULL)
    }

    val title get() = "$label · $sizeMm mm"
    val choice get() = if (board == BoardType.BLOCK) title else "$title · ${position.label}"
    val defaultPocketFingers get() = when (this) {
        BLOCK_MONO -> Digit.MIDDLE.bit
        BLOCK_DUO, POCKET_25_SHORT -> Digit.MIDDLE.bit or Digit.RING.bit
        POCKET_25_DEEP -> Digit.INDEX.bit or Digit.MIDDLE.bit
        else -> null
    }
    val trainingGrip get() = when (this) {
        INSET_30_SHORT -> POCKET_25_SHORT
        INSET_30_DEEP -> POCKET_25_DEEP
        else -> this
    }

    companion object {
        fun selectable(board: BoardType) = entries.filter { it.board == board && !it.inset }
    }
}

internal enum class Technique(val label: String) {
    OPEN("Open hand"), HALF("Half crimp"), FULL("Full crimp"), PINCH("Pinch"),
}

internal enum class Digit(val label: String) {
    INDEX("Index"), MIDDLE("Middle"), RING("Ring"), LITTLE("Little"), THUMB("Thumb");
    val bit get() = 1 shl ordinal
}

internal const val ALL_FINGERS = 15
internal const val PREP_SECONDS = 5
private const val INITIAL_PREP_SECONDS = 20
internal const val MAX_PLAN_SECONDS = 4 * 60 * 60L
internal const val MAX_EXERCISES = 64
internal const val MAX_STEPS = 16000
internal const val MAX_NAME = 80

internal const val MAX_WEIGHT_KG = 200
internal val HANG_RANGE = 1..600
internal val PREPARATION_REST_RANGE = 0..1800
internal val REPETITION_RANGE = 1..1000

internal fun gripsAllow(grip: Grip, fingers: Int, technique: Technique): Boolean {
    if (fingers !in 1..31) return false
    val selected = Digit.entries.take(4).filter { fingers and it.bit != 0 }
    val thumb = fingers and Digit.THUMB.bit != 0
    if (selected.isEmpty() || selected.size > grip.capacity ||
        selected.last().ordinal - selected.first().ordinal + 1 != selected.size) return false
    if (grip.pinch) return technique == Technique.PINCH && thumb
    return when (technique) {
        Technique.PINCH -> false
        Technique.OPEN -> !thumb && selected != listOf(Digit.LITTLE)
        Technique.HALF -> !thumb && selected.size >= 2 && !grip.inset
        Technique.FULL -> thumb && selected.size == 4 && grip.capacity == 4
    }
}

internal fun fingerLabel(mask: Int) = Digit.entries.filter { mask and it.bit != 0 }.joinToString(", ") { it.label }

internal fun weightLabel(weight: Double): String = when {
    weight == 0.0 -> "Body weight"
    weight % 1 == 0.0 -> "${if (weight > 0) "+" else ""}${weight.toInt()} kg"
    else -> "${if (weight > 0) "+" else ""}$weight kg"
}

internal data class Exercise(
    val grip: Grip = Grip.OUTER_20,
    val fingers: Int = ALL_FINGERS,
    val technique: Technique = Technique.OPEN,
    val weight: Double = 0.0,
    val hang: Int = 7,
    val rest: Int = 10,
    val repetitions: Int = 3,
    val restOverrides: Map<Int, Int> = emptyMap(),
    val warmUp: Int = 0,
) {
    fun preparationSeconds(first: Boolean) = when {
        warmUp > 0 -> warmUp
        first -> INITIAL_PREP_SECONDS
        else -> PREP_SECONDS
    }
    fun restAfter(rep: Int) = restOverrides[rep] ?: rest
    val duration get() = hang.toLong() * repetitions + rest.toLong() * (repetitions - 1) +
        restOverrides.values.sumOf { it.toLong() - rest }

    fun issue(): String? = when {
        !gripsAllow(grip, fingers, technique) -> "Choose a finger combination that fits this grip and technique."
        !weight.isFinite() || abs(weight) > MAX_WEIGHT_KG -> "Enter a weight from −200 to 200 kg."
        hang !in HANG_RANGE -> "Enter a hang time from 1 to 600 seconds."
        warmUp !in PREPARATION_REST_RANGE -> "Enter a warm-up time from 0 to 1800 seconds."
        rest !in PREPARATION_REST_RANGE || restOverrides.any { (rep, seconds) ->
            rep !in 1 until repetitions || seconds !in PREPARATION_REST_RANGE
        } -> "Enter rest times from 0 to 1800 seconds."
        repetitions !in REPETITION_RANGE -> "Enter 1–1000 repetitions."
        else -> null
    }
}

internal fun newId() = UUID.randomUUID().toString()

internal data class Plan(val id: String = newId(), val name: String, val exercises: List<Exercise>) {
    val duration get() = exercises.foldIndexed(0L) { index, total, exercise ->
        total + exercise.duration + exercise.preparationSeconds(first = index == 0)
    }

    fun issue(allowLegacyDuration: Boolean = false): String? = when {
        name.isBlank() || name.length > MAX_NAME -> "Enter a plan name of up to $MAX_NAME characters."
        exercises.isEmpty() || exercises.size > MAX_EXERCISES -> "A plan needs 1–$MAX_EXERCISES exercises."
        exercises.any { it.issue() != null } -> exercises.firstNotNullOf { it.issue() }
        duration > MAX_PLAN_SECONDS && (!allowLegacyDuration || exercises.first().warmUp != 0 ||
            duration - INITIAL_PREP_SECONDS + PREP_SECONDS > MAX_PLAN_SECONDS) -> "A plan can last up to four hours."
        else -> null
    }
    fun duplicate() = copy(id = newId(), name = "${name.take(MAX_NAME - 5)} copy")

    companion object {
        fun example() = Plan(name = "Example workout", exercises = listOf(
            Exercise(hang = 5, rest = 5, repetitions = 2),
            Exercise(grip = Grip.OUTER_30, hang = 5, rest = 5, repetitions = 2),
        ))
    }
}

internal enum class Outcome(val label: String) { COMPLETE("Completed"), SKIPPED("Skipped"), ABORTED("Interrupted") }
internal data class Interval(
    val exercise: Int, val repetition: Int, val millis: Long, val outcome: Outcome,
)
internal data class Session(
    val id: String, val plan: Plan, val startedAt: Long, val elapsed: Long,
    val finished: Boolean, val intervals: List<Interval>,
) {
    val completed get() = intervals.count { it.outcome == Outcome.COMPLETE }
    val skipped get() = intervals.count { it.outcome == Outcome.SKIPPED }
    val holdMillis get() = intervals.filter { it.outcome == Outcome.COMPLETE }.sumOf { it.millis }
}

internal data class Library(
    val plans: List<Plan>, val history: List<Session> = emptyList(),
    val lastPlan: String? = null, val ongoing: Session? = null,
)

internal data class Backup(val plans: List<Plan>, val history: List<Session>, val single: Boolean)
internal data class Merge(val library: Library, val conflicting: Int, val added: Int)

internal fun mergeBackup(current: Library, backup: Backup, replace: Boolean): Merge {
    val plans = current.plans.associateBy { it.id }.toMutableMap()
    val sessions = current.history.associateBy { it.id }.toMutableMap()
    val remapped = mutableMapOf<String, String>()
    var conflicting = 0
    var added = 0
    for (plan in backup.plans) {
        val existing = plans[plan.id]
        if (existing == plan) continue
        if (existing != null) conflicting++
        val imported = if (existing != null && !replace) {
            plans.values.firstOrNull { it.id != plan.id && it.copy(id = plan.id) == plan }
                ?: plan.copy(id = newId())
        } else plan
        if (imported.id != plan.id) remapped[plan.id] = imported.id
        if (plans[imported.id] != imported) {
            plans[imported.id] = imported
            added++
        }
    }
    for (session in backup.history) {
        val planId = remapped[session.plan.id] ?: session.plan.id
        val candidate = session.copy(plan = session.plan.copy(id = planId))
        val existing = sessions[session.id]
        if (existing == candidate) continue
        if (existing != null) conflicting++
        val imported = if (existing != null && !replace) {
            if (sessions.values.any { it.copy(id = candidate.id) == candidate }) continue
            candidate.copy(id = newId())
        } else candidate
        sessions[imported.id] = imported
        added++
    }
    return Merge(current.copy(plans = plans.values.toList(), history = sessions.values.toList()), conflicting, added)
}

internal object TrainingJson {
    private const val VERSION = 2
    const val MAX_BYTES = 16 * 1024 * 1024

    fun encodePlan(plan: Plan) = envelope("plan").put("plan", planObject(plan)).toString(2)
    fun encodeBackup(library: Library) = envelope("backup")
        .put("plans", array(library.plans, ::planObject))
        .put("history", array(library.history, ::sessionObject)).toString(2)

    fun encodeLibrary(library: Library) = envelope("library")
        .put("plans", array(library.plans, ::planObject))
        .put("history", array(library.history, ::sessionObject))
        .put("lastPlan", library.lastPlan ?: JSONObject.NULL)
        .put("ongoing", library.ongoing?.let(::sessionObject) ?: JSONObject.NULL).toString()

    fun decodeBackup(text: String): Backup {
        val json = read(text)
        return when (json.string("kind")) {
            "plan" -> Backup(listOf(plan(json.getJSONObject("plan"), json.legacy)), emptyList(), true)
            "backup" -> Backup(plans(json), history(json), false)
            else -> error("Unknown export type.")
        }
    }

    fun decodeLibrary(text: String): Library {
        val json = read(text)
        require(json.string("kind") == "library")
        val plans = plans(json)
        val history = history(json)
        return Library(plans, history, json.get("lastPlan").let {
            if (it == JSONObject.NULL) null else json.id("lastPlan").takeIf { id -> plans.any { p -> p.id == id } }
        }, json.optJSONObject("ongoing")?.let { session(it, json.legacy) })
    }

    private fun read(text: String): JSONObject {
        val input = org.json.JSONTokener(text)
        val root = input.nextValue() as? JSONObject ?: error("Expected a JSON object.")
        require(input.nextClean() == 0.toChar())
        require(root.int("formatVersion") in 1..VERSION) { "Unsupported file version." }
        return root
    }

    private fun envelope(kind: String) = JSONObject().put("formatVersion", VERSION).put("kind", kind)

    private val JSONObject.legacy get() = int("formatVersion") == 1
    private fun plans(json: JSONObject) = json.list("plans", 10000) { plan(it, json.legacy) }.unique(Plan::id)
    private fun history(json: JSONObject) = json.list("history", 50000) { session(it, json.legacy) }.unique(Session::id)

    private fun planObject(plan: Plan) = JSONObject().put("id", plan.id).put("name", plan.name)
        .put("exercises", array(plan.exercises, ::exerciseObject))

    private fun plan(json: JSONObject, legacy: Boolean, keepRecordedGrips: Boolean = false): Plan {
        val plan = Plan(json.id("id"), json.string("name"), json.list("exercises", MAX_EXERCISES) { exercise(it, legacy) })
        require(plan.issue(allowLegacyDuration = true) == null)
        if (keepRecordedGrips || plan.exercises.none { it.grip.inset }) return plan
        return plan.copy(exercises = plan.exercises.map { it.copy(grip = it.grip.trainingGrip) })
    }

    private fun exerciseObject(item: Exercise) = JSONObject().put("grip", item.grip.name)
        .put("fingers", item.fingers).put("technique", item.technique.name).put("weight", item.weight)
        .put("hang", item.hang).put("rest", item.rest).put("repetitions", item.repetitions)
        .put("warmUp", item.warmUp).apply {
            if (item.restOverrides.isNotEmpty()) put("restOverrides", array(item.restOverrides.entries.toList()) {
                JSONObject().put("after", it.key).put("seconds", it.value)
            })
        }

    private fun exercise(json: JSONObject, legacy: Boolean): Exercise {
        val reps = json.int("repetitions")
        val rest = json.int("rest")
        val groups = if (legacy) json.int("sets").also { require(it in 1..20 && reps in 1..50) } else 1
        val pauses = when {
            legacy -> {
                val gap = json.int("setRest").also { require(it in PREPARATION_REST_RANGE) }
                if (gap == rest) emptyMap() else (1 until groups).associate { it * reps to gap }
            }
            json.has("restOverrides") -> json.list("restOverrides", REPETITION_RANGE.last) {
                it.int("after") to it.int("seconds")
            }.unique { it.first }.toMap()
            else -> emptyMap()
        }
        return Exercise(
            Grip.valueOf(json.string("grip")), json.int("fingers"), Technique.valueOf(json.string("technique")),
            json.number("weight").toDouble(), json.int("hang"), rest, reps * groups,
            restOverrides = pauses, warmUp = if (json.has("warmUp")) json.int("warmUp") else 0,
        )
    }

    private fun sessionObject(session: Session) = JSONObject().put("id", session.id)
        .put("plan", planObject(session.plan)).put("startedAt", session.startedAt)
        .put("elapsed", session.elapsed).put("finished", session.finished)
        .put("intervals", array(session.intervals) { interval ->
            JSONObject().put("exercise", interval.exercise)
                .put("repetition", interval.repetition).put("millis", interval.millis)
                .put("outcome", interval.outcome.name)
        })

    private fun session(json: JSONObject, legacy: Boolean): Session {
        val source = json.getJSONObject("plan")
        val plan = plan(source, legacy, keepRecordedGrips = true)
        val started = json.long("startedAt").also { require(it in 1..253402300799999L) }
        val elapsed = json.long("elapsed").also { require(it in 0..Long.MAX_VALUE / 50000) }
        val intervals = json.list("intervals", MAX_STEPS) {
            val index = it.int("exercise")
            val exercise = plan.exercises.getOrNull(index) ?: error("Unknown exercise.")
            var rep = it.int("repetition")
            if (legacy) {
                val original = source.getJSONArray("exercises").getJSONObject(index)
                val group = it.int("set")
                val count = original.int("repetitions")
                require(group in 1..original.int("sets") && rep in 1..count)
                rep += (group - 1) * count
            }
            val item = Interval(index, rep, it.long("millis"), Outcome.valueOf(it.string("outcome")))
            require(rep in 1..exercise.repetitions && item.millis in 0..elapsed)
            if (legacy) {
                require(item.millis <= exercise.hang * 1000L)
                if (item.outcome == Outcome.COMPLETE) require(item.millis == exercise.hang * 1000L)
            }
            item
        }.unique { it.exercise to it.repetition }
        require(intervals.sumOf { it.millis } <= elapsed)
        return Session(json.id("id"), plan, started, elapsed, json.get("finished") as Boolean, intervals)
    }

    private fun <T> array(items: List<T>, encode: (T) -> JSONObject) =
        JSONArray().apply { items.forEach { put(encode(it)) } }

    private fun <T> JSONObject.list(key: String, limit: Int, decode: (JSONObject) -> T): List<T> {
        val items = getJSONArray(key)
        require(items.length() <= limit)
        return List(items.length()) { decode(items.getJSONObject(it)) }
    }

    private fun <T, K> List<T>.unique(key: (T) -> K) = also { require(map(key).toSet().size == size) }

    private fun JSONObject.string(key: String) = get(key) as String
    private fun JSONObject.id(key: String) = string(key).also { require(UUID.fromString(it).toString() == it) }
    private fun JSONObject.number(key: String) = get(key) as Number
    private fun JSONObject.long(key: String): Long {
        val number = number(key)
        val long = number.toLong()
        require(number.toDouble() == long.toDouble())
        return long
    }
    private fun JSONObject.int(key: String) = long(key).also { require(it in Int.MIN_VALUE..Int.MAX_VALUE) }.toInt()
}
