package com.philipthamm.crimp360

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.roundToInt

internal const val BG = 0xff101719.toInt()
internal const val PANEL = 0xff192427.toInt()
internal const val PAPER = 0xffeef6f2.toInt()
internal const val MUTED = 0xffaebfba.toInt()
internal const val RED = 0xffffa69d.toInt()
internal const val BADGE_GREEN = 0xff35a85c.toInt()
private const val ROUND_BUTTON_SIZE = 52

internal val Context.accentColor get() = getColor(R.color.ui_accent)

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

internal fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

internal fun Context.line() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }

internal fun Context.text(value: String, size: Float, color: Int = PAPER, bold: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

internal fun Context.panel(color: Int, radius: Int) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

internal fun Context.ripple(color: Int, radius: Int): RippleDrawable {
    val accent = accentColor
    val tint = if (color == accent) 0x22ffffff else (accent and 0x00ffffff) or 0x18000000
    return RippleDrawable(ColorStateList.valueOf(tint), panel(color, radius), panel(Color.WHITE, radius))
}

internal fun Context.iconButton(icon: Int, label: String, action: () -> Unit) =
    ImageButton(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(accentColor)
        background = ripple(PANEL, 16)
        contentDescription = label
        tooltipText = label
        setOnClickListener { action() }
    }

internal fun Context.roundIconButton(icon: Int, label: String, tint: Int = PAPER, action: () -> Unit) =
    iconButton(icon, label, action).apply {
        layoutParams = LinearLayout.LayoutParams(dp(ROUND_BUTTON_SIZE), dp(ROUND_BUTTON_SIZE))
        background = ripple(PANEL, ROUND_BUTTON_SIZE / 2)
        imageTintList = ColorStateList.valueOf(tint)
        scaleType = ImageView.ScaleType.FIT_CENTER
        padding(10, 10)
    }

internal fun View.padding(horizontal: Int, vertical: Int) {
    setPadding(context.dp(horizontal), context.dp(vertical), context.dp(horizontal), context.dp(vertical))
}

internal fun Context.exerciseFact(icon: Int, value: String, description: String) =
    text(value, 14f, PAPER).apply {
        gravity = Gravity.CENTER_VERTICAL
        val symbol = requireNotNull(getDrawable(icon)).mutate().apply {
            setTint(accentColor)
            setBounds(0, 0, dp(18), dp(18))
        }
        setCompoundDrawablesRelative(symbol, null, null, null)
        compoundDrawablePadding = dp(6)
        contentDescription = description
        setPadding(0, dp(3), dp(4), dp(3))
    }

internal fun Context.exerciseProperties(exercise: Exercise) = column().apply {
    val grip = exercise.grip
    val fingers = Digit.entries.filter { exercise.fingers and it.bit != 0 }
    val weight = weightLabel(exercise.weight)
    addView(line().apply {
        addView(exerciseFact(R.drawable.ic_grip, grip.title, "Grip, ${grip.title}, ${grip.position.label}"),
            LinearLayout.LayoutParams(0, -2, 1.2f))
        addView(exerciseFact(R.drawable.ic_technique, exercise.technique.label, "Technique, ${exercise.technique.label}"),
            LinearLayout.LayoutParams(0, -2, 1f))
    })
    addView(line().apply {
        addView(exerciseFact(R.drawable.ic_fingers, fingers.joinToString(" · ") { it.label.take(1) },
            "Fingers, ${fingerLabel(exercise.fingers)}"), LinearLayout.LayoutParams(0, -2, 1.2f))
        addView(exerciseFact(R.drawable.ic_weight, weight, "Weight, $weight"), LinearLayout.LayoutParams(0, -2, 1f))
    })
}

internal fun LinearLayout.addWorkoutProperties(
    exercise: Exercise,
    showProperty: (View, String, String) -> Unit,
) {
    val load = if (exercise.weight == 0.0) "+0" else
        DecimalFormat("+0.##;-0.##", DecimalFormatSymbols(Locale.ROOT)).format(exercise.weight)
    val techniqueIcon = when (exercise.technique) {
        Technique.OPEN -> R.drawable.ic_open_hand
        Technique.HALF -> R.drawable.ic_half_crimp
        Technique.PINCH -> R.drawable.ic_grip
        Technique.FULL -> R.drawable.ic_full_crimp
    }

    fun property(icon: Int, title: String, detail: String, value: String) {
        addView(Button(context).apply {
            val symbol = requireNotNull(context.getDrawable(icon)).mutate().apply {
                setTint(context.accentColor)
                val size = context.dp(20)
                setBounds(0, 0, size, size)
            }
            text = value
            textSize = 12f
            setTextColor(PAPER)
            includeFontPadding = false
            gravity = Gravity.CENTER
            minWidth = 0
            minHeight = 0
            setMinimumWidth(0)
            setMinimumHeight(0)
            isSingleLine = true
            setPadding(context.dp(8), context.dp(7), context.dp(8), 0)
            stateListAnimator = null
            compoundDrawablePadding = context.dp(1)
            setCompoundDrawables(null, symbol, null, null)
            setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, TypedValue.COMPLEX_UNIT_SP)
            background = context.ripple(PANEL, ROUND_BUTTON_SIZE / 2)
            contentDescription = "$title, $detail"
            setOnClickListener { showProperty(it, title, detail) }
        }, LinearLayout.LayoutParams(context.dp(ROUND_BUTTON_SIZE), context.dp(ROUND_BUTTON_SIZE)).apply {
            marginStart = context.dp(6)
        })
    }

    property(R.drawable.ic_weight, "Weight", weightLabel(exercise.weight), load)
    property(R.drawable.ic_grip, "Grip", exercise.grip.choice, exercise.grip.sizeMm.toString())
    property(R.drawable.ic_fingers, "Fingers", fingerLabel(exercise.fingers), exercise.fingers.countOneBits().toString())
    property(techniqueIcon, "Grip technique", exercise.technique.label, exercise.technique.name.take(1))
}
