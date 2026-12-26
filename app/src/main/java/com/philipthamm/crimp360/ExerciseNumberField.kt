package com.philipthamm.crimp360

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.NumberPicker

internal class ExerciseNumberField(
    private val host: MainActivity,
    private val label: String,
    initial: Int,
    private val range: IntRange,
    private var idleLabel: String? = null,
    private val confirmActivation: (activate: () -> Unit) -> Unit = { it() },
) {
    var value = initial
        private set
    private var changed: (Int) -> Unit = {}

    fun onChange(action: (Int) -> Unit) {
        changed = action
    }

    // A normal button lets the surrounding ScrollView intercept swipes until a tap.
    private val activate = Button(host).apply {
        id = View.generateViewId()
        stateListAnimator = null
        background = host.ripple(Color.TRANSPARENT, 16)
        setOnClickListener {
            confirmActivation activateWheel@{
                if (!isAttachedToWindow) return@activateWheel
                host.activeWheel?.lock()
                host.activeWheel = this@ExerciseNumberField
                showWheel(active = true)
            }
        }
    }
    private val slot = FrameLayout(host)
    val view = host.column().apply {
        addView(host.text(label, 13f, MUTED).apply {
            labelFor = activate.id
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, -2))
        addView(slot, LinearLayout.LayoutParams(host.dp(108), host.dp(94)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = host.dp(4)
        })
    }

    init {
        showWheel(active = false)
    }

    fun contains(event: MotionEvent): Boolean {
        val bounds = Rect()
        return slot.getGlobalVisibleRect(bounds) && bounds.contains(event.rawX.toInt(), event.rawY.toInt())
    }

    fun lock() {
        host.activeWheel = null
        showWheel(active = false)
    }

    private fun showWheel(active: Boolean) {
        // Detach the old wheel so a fling cannot keep changing an inactive value.
        slot.removeAllViews()
        if (!active && idleLabel != null) {
            activate.text = idleLabel
            activate.isAllCaps = false
            activate.setTextColor(PAPER)
            activate.background = host.ripple(PANEL, 16)
            activate.contentDescription = "$label, $idleLabel. Tap to adjust"
            slot.addView(activate, FrameLayout.LayoutParams(-1, -1))
            return
        }
        val picker = InlineNumberPicker(host)
        // Android requires non-negative indices. Only signed weights need an offset.
        val offset = minOf(0, range.first)
        picker.maxValue = range.last - offset
        picker.minValue = range.first - offset
        if (offset < 0) {
            // The native numeric input filter strips the sign from formatted values.
            for (index in 0 until picker.childCount) {
                (picker.getChildAt(index) as? EditText)?.filters = emptyArray()
            }
            picker.setFormatter { (offset + it).toString() }
        }
        picker.wrapSelectorWheel = false
        picker.value = value - offset
        picker.descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
        picker.background = host.panel(PANEL, 16).apply {
            if (active) setStroke(host.dp(2), host.accentColor)
        }
        picker.textColor = PAPER
        picker.selectionDividerHeight = host.dp(1)
        slot.addView(picker, FrameLayout.LayoutParams(-1, -1))
        if (!active) {
            picker.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            picker.isFocusable = false
            activate.text = ""
            activate.background = host.ripple(Color.TRANSPARENT, 16)
            activate.contentDescription = "$label, $value. Tap to adjust"
            slot.addView(activate, FrameLayout.LayoutParams(-1, -1))
            return
        }
        picker.contentDescription = label
        picker.setOnValueChangedListener { _, _, index ->
            value = offset + index
            idleLabel = null
            changed(value)
        }
    }
}

// The native center click opens the text editor. Keep the keyboard closed.
@SuppressLint("ClickableViewAccessibility")
private class InlineNumberPicker(context: Context) : NumberPicker(context) {
    override fun performClick() = true
    override fun performLongClick() = true
}
