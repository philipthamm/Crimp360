package com.philipthamm.crimp360

import android.app.Dialog
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

internal class AppDialog(private val host: MainActivity, title: String, icon: Int) : Dialog(host) {
    private val body = host.column().apply { padding(16, 16) }

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setTitle(title)
        setCanceledOnTouchOutside(true)
        window?.setBackgroundDrawable(host.panel(PANEL, 24))
        body.addView(row(title, icon, 20f, bold = true).apply { isAccessibilityHeading = true })
        setContentView(ScrollView(host).apply { addView(body) })
    }

    override fun show() {
        super.show()
        val width = host.resources.configuration.screenWidthDp
        window?.setLayout(host.dp(minOf(420, width - 36)), -2)
    }

    private fun row(label: String, icon: Int, size: Float, color: Int = PAPER, bold: Boolean = false) =
        host.text(label, size, color, bold).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = host.dp(50)
            padding(10, 8)
            val symbol = requireNotNull(host.getDrawable(icon)).mutate().apply {
                setTint(if (color == RED) RED else host.accentColor)
                setBounds(0, 0, host.dp(22), host.dp(22))
            }
            setCompoundDrawablesRelative(symbol, null, null, null)
            compoundDrawablePadding = host.dp(14)
        }

    fun content(view: View) = body.addView(view)

    fun message(value: String) = content(host.text(value, 16f, MUTED).apply { padding(10, 10) })

    fun info(label: String, value: String, icon: Int, open: (() -> Unit)? = null) {
        content(host.settingsRow(icon, host.column().apply {
            addView(host.text(label, 13f, MUTED))
            addView(host.text(value, 16f, if (open == null) PAPER else host.accentColor))
        }).apply {
            padding(10, 9)
            if (open != null) {
                background = host.ripple(BG, 14)
                isFocusable = true
                setOnClickListener { dismiss(); open() }
            }
        })
    }

    fun action(label: String, icon: Int, destructive: Boolean = false, onClick: () -> Unit): TextView =
        row(label, icon, 17f, if (destructive) RED else PAPER).apply {
            background = host.ripple(PANEL, 14)
            isFocusable = true
            setOnClickListener { dismiss(); onClick() }
            body.addView(this)
        }

    fun closeButton(label: String = "Close") {
        body.addView(host.button(label) { dismiss() }.apply {
            background = host.ripple(BG, 16)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = host.dp(8) })
    }
}

internal fun MainActivity.choose(
    title: String, icon: Int, choices: List<String>, selected: Int, onChoice: (Int) -> Unit,
) {
    val dialog = AppDialog(this, title, icon)
    choices.forEachIndexed { index, label ->
        val checked = index == selected
        dialog.action(label, if (checked) R.drawable.ic_check else icon) { onChoice(index) }.apply {
            isSelected = checked
            if (checked) {
                setTextColor(accentColor)
                background = ripple(BG, 14)
            }
        }
    }
    dialog.closeButton("Cancel")
    dialog.show()
}
