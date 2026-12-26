package com.philipthamm.crimp360

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Library.completedWorkouts get() = history.filter(Session::finished)

internal fun MainActivity.showHistory() {
    val sessions = library.completedWorkouts.sortedByDescending(Session::startedAt)
    val today = LocalDate.now()
    val month = historyMonth ?: YearMonth.from(historyDate ?: today)
    val totals = sessions.groupingBy(Session::localDate).eachCount()
    val shown = historyDate?.let { date -> sessions.filter { it.localDate() == date } } ?: sessions
    render(Screen.HISTORY, "History", ::showHome, actions = {
        addView(button("Statistics", action = ::showStats))
    }) {
        scrollBody {
            addView(line().apply {
                addView(iconButton(R.drawable.ic_previous, "Previous month") {
                    historyDate = null
                    historyMonth = month.minusMonths(1)
                    showHistory()
                })
                addView(text(month.format(DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH)), 18f, PAPER, true)
                    .apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(iconButton(R.drawable.ic_next, "Next month") {
                    historyDate = null
                    historyMonth = month.plusMonths(1)
                    showHistory()
                })
            })
            addView(line().apply {
                for (day in listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")) {
                    addView(text(day, 12f, MUTED).apply {
                        gravity = Gravity.CENTER
                    }, LinearLayout.LayoutParams(0, dp(26), 1f))
                }
            })
            val first = month.atDay(1)
            val offset = first.dayOfWeek.value - 1
            val weeks = (offset + month.lengthOfMonth() + 6) / 7
            repeat(weeks) { week ->
                addView(line().apply {
                    repeat(7) { weekday ->
                        val day = week * 7 + weekday - offset + 1
                        val cell = if (day in 1..month.lengthOfMonth()) {
                            val date = month.atDay(day)
                            val count = totals[date] ?: 0
                            val selected = historyDate == date
                            button(if (count > 0) "$day •" else "$day") {
                                historyDate = date.takeUnless { selected }
                                historyMonth = month
                                showHistory()
                            }.apply {
                                background = ripple(Color.TRANSPARENT, 16)
                                setTextColor(if (selected) accentColor else PAPER)
                                if (count > 0) text = SpannableString("$day •").apply {
                                    setSpan(ForegroundColorSpan(accentColor), length - 1, length,
                                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                                }
                                if (selected) paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
                                setPadding(0, 0, 0, 0)
                                minimumWidth = 0
                                minWidth = 0
                                contentDescription = "${date.format(fullDate)}. $count workouts."
                                isSelected = selected
                            }
                        } else View(this@showHistory)
                        addView(cell, LinearLayout.LayoutParams(0, dp(48), 1f))
                    }
                })
            }
            if (historyDate != null) addView(button("All dates") { historyDate = null; showHistory() })
            if (shown.isEmpty()) {
                addView(text(if (historyDate == null) "No workouts yet" else "No workouts on this date",
                    16f, MUTED).apply { padding(8, 12) })
            }
            for (item in shown) {
                addView(actionRow(item.plan.name, item.dateTimeLabel()) { showDetails(item) })
            }
        }
    }
}

private val fullDate = DateTimeFormatter.ofPattern("EEEE, MMMM d, uuuu", Locale.ENGLISH)

internal fun MainActivity.showDetails(session: Session) {
    render(Screen.DETAILS, "Workout details", ::showHistory) {
        scrollBody {
            addView(text(session.plan.name, 22f, PAPER, true))
            addView(text(session.dateTimeLabel(), 15f, MUTED).apply { padding(0, 6) })
            val status = if (session.finished) "Completed" else "Ended early"
            addView(text("$status · ${clock(session.elapsed / 1000)} training · ${clock(session.holdMillis / 1000)} hanging", 15f))
            session.plan.exercises.forEachIndexed { index, exercise ->
                addView(text(exercise.grip.position.label, 19f, PAPER, true).apply { setPadding(0, dp(18), 0, 0) })
                addView(exerciseProperties(exercise))
                val intervals = session.intervals.filter { it.exercise == index }
                if (intervals.isEmpty()) {
                    addView(text("No hangs logged", 14f, MUTED).apply { padding(0, 4) })
                } else for (item in intervals) {
                    val duration = if (item.millis > 0) " · ${item.millis / 1000.0}s" else ""
                    addView(text("Rep ${item.repetition} · ${item.outcome.label}$duration", 14f, MUTED)
                        .apply { padding(0, 4) })
                }
            }
        }
    }
}

private data class WeightKey(val plan: String, val grip: Grip, val technique: Technique, val fingers: Int)
private data class WeightPoint(val time: Long, val kg: Double, val name: String)

internal fun MainActivity.showStats() {
    val sessions = library.completedWorkouts.sortedBy(Session::startedAt)
    val groups = linkedMapOf<WeightKey, MutableList<WeightPoint>>()
    for (session in sessions) {
        val exercised = session.intervals.filter { it.outcome == Outcome.COMPLETE }.map { it.exercise }.distinct()
        for (index in exercised) {
            val item = session.plan.exercises[index]
            val key = WeightKey(session.plan.id, item.grip, item.technique, item.fingers)
            groups.getOrPut(key, ::mutableListOf).add(WeightPoint(session.startedAt, item.weight, session.plan.name))
        }
    }
    render(Screen.STATS, "Statistics", ::showHistory) {
        scrollBody {
            if (sessions.isEmpty()) {
                addView(text("No workouts yet", 16f, MUTED))
                return@scrollBody
            }
            val days = sessions.map(Session::localDate).toSet().size
            val workouts = if (sessions.size == 1) "1 workout" else "${sessions.size} workouts"
            val trainingDays = if (days == 1) "1 training day" else "$days training days"
            addView(text("$workouts · $trainingDays", 19f, PAPER, true))
            val today = LocalDate.now()
            val week = sessions.count { it.localDate() in today.minusDays(6)..today }
            val month = sessions.count { it.localDate() in today.minusDays(29)..today }
            addView(text("$week in 7 days · $month in 30 days", 14f, MUTED).apply { padding(0, 3) })
            addView(text("${clock(sessions.sumOf(Session::elapsed) / 1000)} training", 16f).apply { padding(0, 5) })
            addView(text("${clock(sessions.sumOf(Session::holdMillis) / 1000)} hanging", 16f))
            if (groups.isEmpty()) return@scrollBody
            addView(text("Added weight", 20f, PAPER, true).apply { setPadding(0, dp(22), 0, 0) })
            for (planGroups in groups.entries.groupBy { it.key.plan }.values) {
                val name = planGroups.last().value.last().name
                addView(text(name, 17f, PAPER, true).apply { setPadding(0, dp(16), 0, 0) })
                for ((key, points) in planGroups) {
                    addView(text("${key.grip.title} · ${key.grip.position.label} · ${key.technique.label}", 14f, MUTED))
                    addView(text(fingerLabel(key.fingers), 14f, MUTED))
                    val first = points.first()
                    val last = points.last()
                    if (points.size == 1) {
                        addView(text(weightLabel(last.kg), 16f, accentColor, true).apply { padding(0, 6) })
                    } else {
                        addView(weightPlot(points), LinearLayout.LayoutParams(-1, dp(78)))
                        addView(line().apply {
                            addView(text("${shortDate(first.time)} · ${weightLabel(first.kg)}", 13f, MUTED),
                                LinearLayout.LayoutParams(0, -2, 1f))
                            addView(text("${shortDate(last.time)} · ${weightLabel(last.kg)}", 13f, MUTED)
                                .apply { gravity = Gravity.END }, LinearLayout.LayoutParams(0, -2, 1f))
                        })
                    }
                }
            }
        }
    }
}

private fun shortDate(time: Long) = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
    .format(java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()))

private fun MainActivity.weightPlot(points: List<WeightPoint>) = object : View(this) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor; strokeWidth = dp(2).toFloat() }
    private val lower = points.minOf { it.kg }
    private val upper = points.maxOf { it.kg }
    private val start = points.first().time
    private val end = points.last().time

    init {
        contentDescription = "Added weight trend in kilograms. Minimum $lower, maximum $upper, ${points.size} entries."
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val inset = dp(8).toFloat()
        val availableWidth = (width - 2 * inset).coerceAtLeast(1f)
        val availableHeight = (height - 2 * inset).coerceAtLeast(1f)
        var previousX = 0f
        var previousY = 0f
        points.forEachIndexed { index, point ->
            val t = if (end == start) index.toDouble() / (points.size - 1) else
                (point.time - start).toDouble() / (end - start)
            val scale = if (upper == lower) .5 else (point.kg - lower) / (upper - lower)
            val x = inset + t.toFloat() * availableWidth
            val y = inset + (1f - scale.toFloat()) * availableHeight
            if (index > 0) canvas.drawLine(previousX, previousY, x, y, paint)
            canvas.drawCircle(x, y, dp(3).toFloat(), paint)
            previousX = x
            previousY = y
        }
    }
}
