package com.philipthamm.crimp360

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.NumberPicker

internal class ExerciseNumberField(
    context: Context,
    label: String,
    initial: Int,
    range: IntRange,
) {
    private val minimum = range.first
    private val picker = InlineNumberPicker(context).apply {
        id = View.generateViewId()
        maxValue = range.last - minimum
        if (minimum < 0) {
            // The native numeric input filter strips the sign from formatted values.
            for (index in 0 until childCount) {
                (getChildAt(index) as? EditText)?.filters = emptyArray()
            }
            setFormatter { (minimum + it).toString() }
        }
        wrapSelectorWheel = false
        value = initial - minimum
        contentDescription = label
        descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
        background = context.panel(PANEL, 16)
        textColor = PAPER
        selectionDividerHeight = context.dp(1)
    }

    val value get() = minimum + picker.value

    fun onChange(action: (Int) -> Unit) {
        picker.setOnValueChangedListener { _, _, value -> action(minimum + value) }
    }

    val view = context.column().apply {
        addView(context.text(label, 13f, MUTED).apply {
            labelFor = picker.id
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, -2))
        addView(picker, LinearLayout.LayoutParams(context.dp(108), context.dp(94)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = context.dp(4)
        })
    }

    // The center of a native wheel normally opens its text editor.
    private class InlineNumberPicker(context: Context) : NumberPicker(context) {
        override fun performClick() = true
        override fun performLongClick() = true
    }
}
