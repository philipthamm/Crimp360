package com.philipthamm.crimp360

import android.app.AlertDialog
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.NumberPicker
import java.math.BigDecimal
import kotlin.math.abs

internal class ExerciseNumberField<T : Number>(
    host: MainActivity,
    val label: String,
    initial: T,
    openPicker: (String, T, (T) -> Unit) -> Unit,
) {
    var value = initial
        private set

    val button = host.button(format(initial)) {
        openPicker(label, value, ::update)
    }.apply {
        contentDescription = "$label, ${format(initial)}"
    }

    private fun update(selected: T) {
        value = selected
        button.text = format(value)
        button.contentDescription = "$label, ${format(value)}"
    }

    private fun format(value: T) = BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
}

internal fun MainActivity.integerField(label: String, initial: Int, range: IntRange) =
    ExerciseNumberField(this, label, initial) { title, value, changed ->
        val picker = numberWheel(range, value, title)
        showNumberDialog(title, listOf(picker)) { changed(picker.value) }
    }

internal fun MainActivity.showWeightPicker(label: String, value: Double, changed: (Double) -> Unit) {
    val magnitude = BigDecimal.valueOf(abs(value))
    val kilograms = magnitude.toInt()
    val fraction = magnitude.remainder(BigDecimal.ONE)
    val hundredths = fraction.movePointRight(2)
    val extra = fraction.takeUnless { hundredths.stripTrailingZeros().scale() <= 0 }
    val sign = numberWheel(0..1, if (value < 0) 0 else 1, "Weight sign").apply {
        displayedValues = arrayOf("−", "+")
    }
    val whole = numberWheel(0..MAX_WEIGHT_KG, kilograms, "Whole kilograms")
    val decimal = numberWheel(0..(if (extra == null) 99 else 100),
        if (extra == null) hundredths.toInt() else 100, "Fractional kilograms").apply {
        displayedValues = Array(maxValue + 1) { entry ->
            if (entry == 100) requireNotNull(extra).stripTrailingZeros().toPlainString().drop(1)
            else ".${entry.toString().padStart(2, '0')}"
        }
    }
    showNumberDialog(label, listOf(sign, whole, decimal)) {
        val remainder = if (decimal.value == 100) requireNotNull(extra) else BigDecimal.valueOf(decimal.value.toLong(), 2)
        val selected = BigDecimal.valueOf(whole.value.toLong()).add(remainder).toDouble()
            .coerceAtMost(MAX_WEIGHT_KG.toDouble())
        changed(if (sign.value == 0) -selected else selected)
    }
}

private fun MainActivity.numberWheel(range: IntRange, initial: Int, label: String) = NumberPicker(this).apply {
    minValue = range.first
    maxValue = range.last
    wrapSelectorWheel = false
    value = initial
    contentDescription = label
    descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
}

private fun MainActivity.showNumberDialog(title: String, wheels: List<NumberPicker>, apply: () -> Unit) {
    val controls = line().apply {
        gravity = Gravity.CENTER
        padding(16, 8)
        wheels.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
    }
    AlertDialog.Builder(this).setTitle(title).setView(controls)
        .setNegativeButton("Cancel", null)
        .setPositiveButton("Done") { _, _ -> apply() }
        .create().apply {
            window?.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            show()
        }
}
