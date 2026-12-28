package com.philipthamm.crimp360

import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.ImageView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.text.TextWatcher
import android.text.Editable
import java.util.Locale
import kotlin.math.roundToInt

internal fun MainActivity.showPlans() {
    render(Screen.PLANS, "Plans", ::showHome, actions = {
        if (failure == null) {
            addView(iconButton(R.drawable.ic_import, "Import plan", ::openImport).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6)
            })
            addView(iconButton(R.drawable.ic_add, "New plan") {
                editPlan(Plan(name = "", exercises = listOf(Exercise())))
            })
        }
    }) {
        scrollBody {
            if (library.plans.isEmpty()) addView(text(failure ?: "No training plans", 16f, MUTED).apply { padding(8, 12) })
            for (plan in library.plans) {
                addView(line().apply {
                    val exercises = if (plan.exercises.size == 1) "1 exercise" else "${plan.exercises.size} exercises"
                    addView(actionRow(plan.name, "$exercises · ${clock(plan.duration)}") { editPlan(plan) },
                        LinearLayout.LayoutParams(0, -2, 1f))
                    addView(iconButton(R.drawable.ic_edit, "Actions for ${plan.name}") { planActions(plan) })
                })
            }
        }
    }
}

private fun MainActivity.editPlan(plan: Plan) {
    draft = plan
    editorIndex = 0
    showEditor()
}

private fun MainActivity.planActions(plan: Plan) {
    val dialog = AppDialog(this, plan.name, R.drawable.ic_plans)
    dialog.action("Edit", R.drawable.ic_edit) { editPlan(plan) }
    dialog.action("Duplicate", R.drawable.ic_copy) {
        val copy = plan.duplicate()
        if (save(library.copy(plans = library.plans + copy))) editPlan(copy)
    }
    dialog.action("Export JSON", R.drawable.ic_export) { export(plan) }
    dialog.action("Delete", R.drawable.ic_delete, destructive = true) {
        val confirm = AppDialog(this, "Delete ${plan.name}?", R.drawable.ic_delete)
        confirm.action("Delete", R.drawable.ic_delete, destructive = true) {
            if (save(library.copy(plans = library.plans.filterNot { it.id == plan.id },
                    lastPlan = library.lastPlan.takeUnless { it == plan.id }))) showPlans()
        }
        confirm.closeButton("Cancel")
        confirm.show()
    }
    dialog.closeButton("Cancel")
    dialog.show()
}

internal fun MainActivity.leaveEditor() {
    val plan = draft
    if (plan == null || plan == library.plans.find { it.id == plan.id } ||
        plan.name.isBlank() && plan.exercises == listOf(Exercise())) {
        draft = null
        showPlans()
        return
    }
    val dialog = AppDialog(this, "Discard unsaved changes?", R.drawable.ic_edit)
    dialog.action("Discard", R.drawable.ic_delete, destructive = true) {
        draft = null
        showPlans()
    }
    dialog.closeButton("Keep editing")
    dialog.show()
}

internal fun MainActivity.showEditor() {
    val plan = draft ?: return showPlans()
    editorIndex = editorIndex.coerceIn(0, maxOf(0, plan.exercises.lastIndex))
    val exercise = plan.exercises.getOrNull(editorIndex)
    board.show(exercise?.grip?.position ?: Position.SHORT, exercise)
    render(Screen.EDITOR, "Edit plan", ::leaveEditor, useBoard = true, actions = {
        addView(iconButton(R.drawable.ic_check, "Save plan") {
            val current = draft ?: return@iconButton
            val checked = current.copy(name = current.name.trim())
            val problem = checked.issue()
            if (problem != null) {
                toast(problem)
                return@iconButton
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
                addView(iconButton(R.drawable.ic_add, "Add exercise") {
                    val current = draft ?: return@iconButton
                    draft = current.copy(exercises = current.exercises + Exercise())
                    showExercise(current.exercises.size)
                })
            }
        })
        val weightFacts = mutableListOf<TextView>()
        if (plan.exercises.isNotEmpty()) {
            val common = plan.exercises.map(Exercise::weight).distinct().singleOrNull()
            val weightField = ExerciseNumberField(
                this@editorScroll, "Added weight for all exercises (kg)", common?.roundToInt() ?: 0,
                -MAX_WEIGHT_KG..MAX_WEIGHT_KG, idleLabel = if (common == null) "Mixed" else null,
            ) { activate ->
                val dialog = AppDialog(this@editorScroll, "Change added weight for all exercises?", R.drawable.ic_weight)
                dialog.action("Change weight", R.drawable.ic_check, onClick = activate)
                dialog.closeButton("Cancel")
                dialog.show()
            }
            weightField.onChange { kg ->
                val current = draft ?: return@onChange
                draft = current.copy(exercises = current.exercises.map { it.copy(weight = kg.toDouble()) })
                val label = weightLabel(kg.toDouble())
                weightFacts.forEach { fact ->
                    fact.text = label
                    fact.contentDescription = "Weight, $label"
                }
            }
            addNumberRow(weightField)
        }
        for ((index, item) in plan.exercises.withIndex()) {
            addView(line().apply {
                addView(actionRow("${item.grip.board.label} · ${item.grip.title}") { showExercise(index) }.apply {
                    val weight = weightLabel(item.weight)
                    addView(line().apply {
                        addView(exerciseFact(R.drawable.ic_technique, item.technique.label, "Technique, ${item.technique.label}"),
                            LinearLayout.LayoutParams(0, -2, 1f))
                        val weightFact = exerciseFact(R.drawable.ic_weight, weight, "Weight, $weight")
                        weightFacts.add(weightFact)
                        addView(weightFact,
                            LinearLayout.LayoutParams(0, -2, 1f))
                    })
                    addView(exerciseFact(R.drawable.ic_repeat, "${item.repetitions} × ${item.hang}s",
                        "Repetitions, ${item.repetitions}. Seconds per hang, ${item.hang}"))
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(iconButton(R.drawable.ic_edit, "Actions for exercise ${index + 1}") { exerciseActions(index) })
            })
        }
    })
}

private fun MainActivity.exerciseActions(index: Int) {
    val plan = draft ?: return
    val exercises = plan.exercises.toMutableList()
    fun update(selected: Int) {
        draft = plan.copy(exercises = exercises)
        editorIndex = selected
        showEditor()
    }
    fun move(target: Int) {
        exercises.add(target, exercises.removeAt(index))
        update(target)
    }
    val dialog = AppDialog(this, exercises[index].grip.title, R.drawable.ic_grip)
    dialog.action("Edit", R.drawable.ic_edit) { showExercise(index) }
    if (index > 0) dialog.action("Move up", R.drawable.ic_up) { move(index - 1) }
    if (index < exercises.lastIndex) dialog.action("Move down", R.drawable.ic_down) { move(index + 1) }
    if (exercises.size < MAX_EXERCISES) dialog.action("Duplicate", R.drawable.ic_copy) {
        exercises.add(index + 1, exercises[index])
        update(index + 1)
    }
    dialog.action("Delete", R.drawable.ic_delete, destructive = true) {
        exercises.removeAt(index)
        update(index.coerceAtMost(exercises.lastIndex))
    }
    dialog.closeButton("Cancel")
    dialog.show()
}

private fun MainActivity.showExercise(index: Int) {
    val initial = draft?.exercises?.getOrNull(index) ?: return
    editorIndex = index
    var selectedGrip = initial.grip.trainingGrip
    var selectedTechnique = initial.technique
    val grip = button(selectedGrip.choice) {}
    val technique = button(selectedTechnique.label) {}
    val fingers = Digit.entries.map { digit ->
        CheckBox(this).apply {
            text = digit.label
            isChecked = initial.fingers and digit.bit != 0
        }
    }
    val weightField = ExerciseNumberField(this, "Added weight (kg)", initial.weight.roundToInt(),
        -MAX_WEIGHT_KG..MAX_WEIGHT_KG)
    // Preserve the saved value until the weight wheel is adjusted.
    var weight = initial.weight
    weightField.onChange { weight = it.toDouble() }
    val warmUp = ExerciseNumberField(this, "Warm-up (seconds)", initial.warmUp, PREPARATION_REST_RANGE)
    val hang = ExerciseNumberField(this, "Hang (seconds)", initial.hang, HANG_RANGE)
    val rest = ExerciseNumberField(this, "Rest (seconds)", initial.rest, PREPARATION_REST_RANGE)
    val reps = ExerciseNumberField(this, "Repetitions", initial.repetitions, REPETITION_RANGE)
    val error = text("", 14f, RED)
    val boards = BoardType.entries.map { type ->
        column().apply {
            gravity = android.view.Gravity.CENTER
            contentDescription = type.label
            padding(4, 6)
            addView(ImageView(context).apply {
                setImageResource(if (type == BoardType.BLOCK) R.drawable.grip_block else R.drawable.training_board)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(-1, dp(64)))
            addView(text(type.label, 14f, PAPER, true))
        }
    }
    val fields = column().apply {
        padding(20, 6)
        labeled("Board", line().apply {
            padding(0, 6)
            boards.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginEnd = dp(4)
            }) }
        })
        labeled("Grip", grip)
        labeled("Grip technique", technique)
        addView(text("Active fingers", 14f, MUTED).apply { setPadding(0, dp(8), 0, 0) })
        fingers.chunked(2).forEach { group ->
            addView(line().apply { group.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f)) } })
        }
        addNumberRow(weightField, warmUp)
        addNumberRow(hang, rest)
        addNumberRow(reps)
        if (initial.restOverrides.isNotEmpty()) {
            addView(text("Custom breaks after reps ${initial.restOverrides.keys.joinToString()}. Changing Rest resets these breaks.", 14f, MUTED))
        }
        addView(error)
    }
    fun selection() = initial.copy(grip = selectedGrip,
        technique = selectedTechnique,
        fingers = Digit.entries.sumOf { if (fingers[it.ordinal].isChecked) it.bit else 0 })
    fun preview() {
        val selected = selection()
        board.show(selected.grip.position, selected)
        error.text = selected.issue().orEmpty()
    }
    fun apply() {
        val edited = selection().copy(
            weight = weight, warmUp = warmUp.value, hang = hang.value, rest = rest.value,
            repetitions = reps.value,
            restOverrides = if (rest.value != initial.rest) emptyMap()
                else initial.restOverrides.filterKeys { it < reps.value },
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
        addView(iconButton(R.drawable.ic_check, "Apply exercise", ::apply))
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
    fun refreshControls() {
        boards.forEachIndexed { index, tile ->
            tile.isSelected = BoardType.entries[index] == selectedGrip.board
            tile.background = panel(PANEL, 14).apply {
                if (tile.isSelected) setStroke(dp(2), accentColor)
            }
        }
        grip.text = selectedGrip.choice
        technique.text = selectedTechnique.label
        technique.isEnabled = selectedGrip.techniques.size > 1
        fingers.forEachIndexed { index, box ->
            box.isEnabled = index != Digit.THUMB.ordinal && selectedTechnique != Technique.FULL &&
                !(selectedGrip.capacity == 1 && index == Digit.LITTLE.ordinal)
        }
        preview()
    }
    fun select(next: Grip, style: Technique = selectedTechnique) {
        val changed = next != selectedGrip
        selectedGrip = next
        selectedTechnique = style.takeIf { it in next.techniques } ?: next.techniques.first()
        val mask = when {
            selectedTechnique == Technique.FULL || next.pinch -> ALL_FINGERS or Digit.THUMB.bit
            changed -> next.defaultPocketFingers ?: if (next.capacity == 2) 6 else ALL_FINGERS
            else -> selection().fingers and ALL_FINGERS
        }
        Digit.entries.forEach { fingers[it.ordinal].isChecked = mask and it.bit != 0 }
        refreshControls()
    }
    boards.forEachIndexed { index, tile ->
        tile.setOnClickListener {
            val type = BoardType.entries[index]
            if (selectedGrip.board != type) select(Grip.selectable(type).first())
        }
    }
    grip.setOnClickListener {
        val grips = Grip.selectable(selectedGrip.board)
        choose("Grip", R.drawable.ic_grip, grips.map(Grip::choice), grips.indexOf(selectedGrip)) { index ->
            if (selectedGrip != grips[index]) select(grips[index])
        }
    }
    technique.setOnClickListener {
        val styles = selectedGrip.techniques
        choose("Grip technique", R.drawable.ic_technique, styles.map(Technique::label),
            styles.indexOf(selectedTechnique)) { index -> select(selectedGrip, styles[index]) }
    }
    fingers.forEach { box ->
        box.setOnCheckedChangeListener { _, checked ->
            if (checked && selectedGrip.capacity == 1) fingers.filter { it != box }.forEach { it.isChecked = false }
            preview()
        }
    }
    refreshControls()
}

private fun LinearLayout.addNumberRow(vararg fields: ExerciseNumberField) {
    addView(context.line().apply {
        gravity = android.view.Gravity.TOP
        padding(0, 6)
        fields.forEach { addView(it.view, LinearLayout.LayoutParams(0, -2, 1f)) }
    })
}

private fun LinearLayout.labeled(label: String, field: View) {
    if (field.id == View.NO_ID) field.id = View.generateViewId()
    addView(context.text(label, 13f, MUTED).apply { labelFor = field.id })
    addView(field, LinearLayout.LayoutParams(-1, -2))
}

internal fun clock(seconds: Long): String = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
