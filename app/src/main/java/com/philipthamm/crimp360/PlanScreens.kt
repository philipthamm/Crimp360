package com.philipthamm.crimp360

import android.app.AlertDialog
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.text.TextWatcher
import android.text.Editable
import java.util.Locale

internal fun MainActivity.showPlans() {
    render(Screen.PLANS, "Plans", ::showHome, actions = {
        if (failure == null) addView(iconButton(R.drawable.ic_add, "New plan") {
            draft = Plan(name = "", exercises = listOf(Exercise()))
            editorIndex = 0
            showEditor()
        })
    }) {
        scrollBody {
            if (library.plans.isEmpty()) addView(text(failure ?: "No training plans", 16f, MUTED).apply { padding(8, 12) })
            for (plan in library.plans) {
                addView(line().apply {
                    val exercises = if (plan.exercises.size == 1) "1 exercise" else "${plan.exercises.size} exercises"
                    addView(actionRow(plan.name, "$exercises · ${clock(plan.duration)}") {
                        draft = plan
                        editorIndex = 0
                        showEditor()
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    addView(button("More") { planActions(plan) }.apply {
                        contentDescription = "More options for ${plan.name}"
                    })
                })
            }
            if (failure == null) addView(button("Import plan", action = ::openImport))
        }
    }
}

private fun MainActivity.planActions(plan: Plan) {
    val items = arrayOf("Duplicate", "Export JSON", "Delete")
    AlertDialog.Builder(this).setTitle(plan.name).setItems(items) { _, where ->
        when (where) {
            0 -> {
                val copy = plan.duplicate()
                if (save(library.copy(plans = library.plans + copy))) {
                    draft = copy
                    editorIndex = 0
                    showEditor()
                }
            }
            1 -> export(plan)
            2 -> AlertDialog.Builder(this).setTitle("Delete ${plan.name}?")
                .setNegativeButton("Cancel", null).setPositiveButton("Delete") { _, _ ->
                    if (save(library.copy(plans = library.plans.filterNot { it.id == plan.id },
                            lastPlan = library.lastPlan.takeUnless { it == plan.id }))) showPlans()
                }.show()
        }
    }.show()
}

internal fun MainActivity.leaveEditor() {
    val plan = draft
    if (plan == null || plan == library.plans.find { it.id == plan.id } ||
        plan.name.isBlank() && plan.exercises == listOf(Exercise())) {
        draft = null
        showPlans()
        return
    }
    AlertDialog.Builder(this).setTitle("Discard unsaved changes?")
        .setNegativeButton("Keep editing", null).setPositiveButton("Discard") { _, _ ->
            draft = null
            showPlans()
        }.show()
}

internal fun MainActivity.showEditor() {
    val plan = draft ?: return showPlans()
    editorIndex = editorIndex.coerceIn(0, maxOf(0, plan.exercises.lastIndex))
    val exercise = plan.exercises.getOrNull(editorIndex)
    board.show(exercise?.grip?.position ?: Position.SHORT, exercise)
    render(Screen.EDITOR, "Edit plan", ::leaveEditor, useBoard = true, actions = {
        addView(button("Save") {
            val current = draft ?: return@button
            val checked = current.copy(name = current.name.trim())
            val problem = checked.issue()
            if (problem != null) {
                toast(problem)
                return@button
            }
            val plans = if (library.plans.any { it.id == checked.id }) {
                library.plans.map { if (it.id == checked.id) checked else it }
            } else library.plans + checked
            if (save(library.copy(plans = plans, lastPlan = checked.id))) {
                draft = null
                showPlans()
            }
        })
    }) {
        if (wide) {
            addView(line().apply {
                attachBoard(this, width = 0, weight = 1.15f)
                addView(editorScroll(plan), LinearLayout.LayoutParams(0, -1, 1f))
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            attachBoard(this, height = 0, weight = 1f)
            addView(editorScroll(plan), LinearLayout.LayoutParams(-1, 0, 1.12f))
        }
    }
}

private fun MainActivity.editorScroll(plan: Plan): ScrollView = ScrollView(this).apply {
    isFillViewport = true
    addView(column().apply {
        padding(16, 6)
        addView(EditText(this@editorScroll).apply {
            hint = "Plan name"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(MAX_NAME))
            setText(plan.name)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(value: Editable?) {
                    draft = draft?.copy(name = value.toString())
                }
            })
        })
        addView(line().apply {
            addView(text(clock(plan.duration), 14f, MUTED).apply {
                contentDescription = "Planned duration ${clock(plan.duration)}"
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (plan.exercises.size < MAX_EXERCISES) {
                addView(button("Add exercise") {
                    val current = draft ?: return@button
                    editorIndex = current.exercises.size
                    draft = current.copy(exercises = current.exercises + Exercise())
                    showEditor()
                    showExercise(editorIndex)
                })
            }
        })
        for ((index, item) in plan.exercises.withIndex()) {
            addView(line().apply {
                addView(actionRow(item.grip.title) {
                    editorIndex = index
                    board.show(item.grip.position, item)
                    showExercise(index)
                }.apply {
                    val weight = weightLabel(item.weight)
                    addView(line().apply {
                        addView(exerciseFact(R.drawable.ic_technique, item.technique.label, "Technique, ${item.technique.label}"),
                            LinearLayout.LayoutParams(0, -2, 1f))
                        addView(exerciseFact(R.drawable.ic_weight, weight, "Weight, $weight"),
                            LinearLayout.LayoutParams(0, -2, 1f))
                    })
                    addView(exerciseFact(R.drawable.ic_repeat, "${item.sets} × ${item.repetitions} × ${item.hang}s",
                        "Sets, ${item.sets}. Repetitions, ${item.repetitions}. Seconds per hang, ${item.hang}"))
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(button("More") { exerciseActions(index) }.apply {
                    contentDescription = "More options for exercise ${index + 1}"
                })
            })
        }
    })
}

private fun MainActivity.exerciseActions(index: Int) {
    val plan = draft ?: return
    val options = buildList {
        if (index > 0) add("Move up")
        if (index < plan.exercises.lastIndex) add("Move down")
        if (plan.exercises.size < MAX_EXERCISES) add("Duplicate")
        add("Delete")
    }
    AlertDialog.Builder(this).setTitle(plan.exercises[index].grip.title)
        .setItems(options.toTypedArray()) { _, selection ->
            val exercises = draft?.exercises?.toMutableList() ?: return@setItems
            when (options[selection]) {
                "Move up" -> { val item = exercises.removeAt(index); exercises.add(index - 1, item); editorIndex = index - 1 }
                "Move down" -> { val item = exercises.removeAt(index); exercises.add(index + 1, item); editorIndex = index + 1 }
                "Duplicate" -> { exercises.add(index + 1, exercises[index]); editorIndex = index + 1 }
                "Delete" -> { exercises.removeAt(index); editorIndex = index.coerceAtMost(exercises.lastIndex) }
            }
            draft = draft?.copy(exercises = exercises)
            showEditor()
        }.show()
}

private fun MainActivity.showExercise(index: Int) {
    val initial = draft?.exercises?.getOrNull(index) ?: return
    val grip = choice(Grip.entries.map(Grip::choice), initial.grip.ordinal, "Grip")
    val technique = choice(Technique.entries.map(Technique::label), initial.technique.ordinal, "Grip technique")
    val fingers = Digit.entries.map { digit ->
        CheckBox(this).apply {
            text = digit.label
            isChecked = initial.fingers and digit.bit != 0
        }
    }
    val weight = number(initial.weight.toString(), signedDecimal = true)
    val warmUp = number(initial.warmUp.toString())
    val hang = number(initial.hang.toString())
    val rest = number(initial.rest.toString())
    val reps = number(initial.repetitions.toString())
    val sets = number(initial.sets.toString())
    val setRest = number(initial.setRest.toString())
    val error = text("", 14f, RED)
    val fields = column().apply {
        padding(20, 6)
        labeled("Grip", grip)
        labeled("Grip technique", technique)
        addView(text("Active fingers", 14f, MUTED).apply { setPadding(0, dp(8), 0, 0) })
        fingers.chunked(2).forEach { group ->
            addView(line().apply { group.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f)) } })
        }
        labeled("Added weight (kg)", weight)
        labeled("Warm-up (seconds)", warmUp)
        addView(line().apply {
            addView(column().apply { labeled("Hang (seconds)", hang) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(column().apply { labeled("Rest (seconds)", rest) }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        addView(line().apply {
            addView(column().apply { labeled("Repetitions", reps) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(column().apply { labeled("Sets", sets) }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        labeled("Set rest (seconds)", setRest)
        addView(error)
    }
    fun selection() = initial.copy(grip = Grip.entries[grip.selectedItemPosition],
        technique = Technique.entries[technique.selectedItemPosition],
        fingers = Digit.entries.sumOf { if (fingers[it.ordinal].isChecked) it.bit else 0 })
    fun preview() {
        val selected = selection()
        board.show(selected.grip.position, selected)
        error.text = selected.issue().orEmpty()
    }
    fun apply() {
        val edited = selection().copy(
            weight = weight.text.toString().replace(',', '.').toDoubleOrNull() ?: Double.NaN,
            warmUp = if (warmUp.text.isBlank()) 0 else warmUp.integer(),
            hang = hang.integer(), rest = rest.integer(), repetitions = reps.integer(),
            sets = sets.integer(), setRest = setRest.integer(),
        )
        val issue = edited.issue()
        if (issue != null) {
            error.text = issue
            toast(issue)
            return
        }
        val current = draft ?: return
        draft = current.copy(exercises = current.exercises.toMutableList().apply { set(index, edited) })
        showEditor()
    }
    render(Screen.EXERCISE, "Exercise", ::showEditor, useBoard = true, actions = {
        addView(button("Apply", action = ::apply))
    }) {
        val form = ScrollView(this@showExercise).apply { addView(fields) }
        if (wide) {
            addView(line().apply {
                attachBoard(this, width = 0, weight = 1.15f)
                addView(form, LinearLayout.LayoutParams(0, -1, 1f))
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            attachBoard(this, height = 0, weight = 1f)
            addView(form, LinearLayout.LayoutParams(-1, 0, 1.2f))
        }
    }
    val watcher = object : android.widget.AdapterView.OnItemSelectedListener {
        override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
            if (grip.selectedItemPosition >= 0 && technique.selectedItemPosition >= 0) preview()
        }
    }
    grip.onItemSelectedListener = watcher
    technique.onItemSelectedListener = watcher
    fingers.forEach { it.setOnCheckedChangeListener { _, _ -> preview() } }
    preview()
}

private fun MainActivity.choice(items: List<String>, index: Int, label: String) = Spinner(this).apply {
    adapter = ArrayAdapter(this@choice, android.R.layout.simple_spinner_dropdown_item, items)
    setSelection(index)
    contentDescription = label
    minimumHeight = dp(46)
}

private fun MainActivity.number(current: String, signedDecimal: Boolean = false) =
    EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or
            (if (signedDecimal) InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL else 0)
        filters = arrayOf(InputFilter.LengthFilter(12))
        setText(current)
        setSingleLine()
    }

private fun LinearLayout.labeled(label: String, field: View) {
    if (field.id == View.NO_ID) field.id = View.generateViewId()
    addView(context.text(label, 13f, MUTED).apply { labelFor = field.id })
    addView(field, LinearLayout.LayoutParams(-1, -2))
}

private fun EditText.integer(): Int = text.toString().toIntOrNull() ?: -1
internal fun clock(seconds: Long): String = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
