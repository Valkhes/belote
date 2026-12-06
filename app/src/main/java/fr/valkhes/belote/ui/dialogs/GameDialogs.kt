package fr.valkhes.belote.ui.dialogs

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import fr.valkhes.belote.R
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.ui.ButtonStyle
import fr.valkhes.belote.ui.Widgets

/** All pop-up windows of the game screen, built with large touch targets. */
class GameDialogs(private val context: Context) {

    private fun dp(value: Float) = Widgets.dp(context, value)

    private fun column(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = dp(16f)
        setPadding(pad, pad, pad, pad)
    }

    private fun spaced(view: View, weight: Float = 0f) {
        val params = if (weight > 0f) {
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
        } else {
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val m = dp(4f)
        params.setMargins(m, m, m, m)
        view.layoutParams = params
    }

    private fun title(text: String, color: Int = Color.parseColor("#212121")): TextView =
        Widgets.text(context, Widgets.TEXT_LARGE_SP, bold = true, color = color).apply {
            this.text = text
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12f))
        }

    private fun show(content: View, cancelable: Boolean = true): AlertDialog {
        val scroll = ScrollView(context).apply { addView(content) }
        val dialog = Widgets.dialog(context).setView(scroll).setCancelable(cancelable).create()
        dialog.show()
        return dialog
    }

    /** A list of large buttons, one per choice. */
    fun choices(titleText: String, options: List<Pair<String, () -> Unit>>, highlighted: Int = -1) {
        val content = column()
        content.addView(title(titleText))
        var dialog: AlertDialog? = null
        options.forEachIndexed { i, (label, action) ->
            val style = if (i == highlighted) ButtonStyle.PRIMARY else ButtonStyle.NORMAL
            val button = Widgets.button(context, label, style) {
                dialog?.dismiss()
                action()
            }
            spaced(button)
            content.addView(button)
        }
        val close = Widgets.button(context, context.getString(R.string.action_close), ButtonStyle.ACCENT) { dialog?.dismiss() }
        spaced(close)
        content.addView(close)
        dialog = show(content)
    }

    fun confirm(message: String, onYes: () -> Unit) {
        val content = column()
        content.addView(title(message))
        var dialog: AlertDialog? = null
        val buttons = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val no = Widgets.button(context, context.getString(R.string.action_no)) { dialog?.dismiss() }
        val yes = Widgets.button(context, context.getString(R.string.action_yes), ButtonStyle.PRIMARY) {
            dialog?.dismiss()
            onYes()
        }
        spaced(no, 1f)
        spaced(yes, 1f)
        buttons.addView(no)
        buttons.addView(yes)
        content.addView(buttons)
        dialog = show(content)
    }

    /**
     * A headline, a few lines of details, and one button. Closing it any other way (back key,
     * touch outside) does the same as the button, so the game never gets stuck.
     */
    fun summary(headline: String, headlineColor: Int, lines: List<String>, buttonLabel: String, onClose: () -> Unit) {
        val content = column()
        content.addView(title(headline, headlineColor))
        for (line in lines) {
            content.addView(Widgets.text(context, Widgets.TEXT_NORMAL_SP).apply {
                text = line
                gravity = Gravity.CENTER
                setPadding(0, dp(4f), 0, dp(4f))
            })
        }
        var dialog: AlertDialog? = null
        var closed = false
        fun close() {
            if (closed) return
            closed = true
            dialog?.dismiss()
            onClose()
        }
        val button = Widgets.button(context, buttonLabel, ButtonStyle.PRIMARY, Widgets.TEXT_LARGE_SP) { close() }
        spaced(button)
        content.addView(button)
        dialog = show(content)
        dialog.setOnCancelListener { close() }
    }

    /** The rules, in short titled sections, adapted to the number of players. */
    fun rules(mode: Mode) {
        val content = column()
        content.addView(title(context.getString(R.string.rules_title)))
        val sections = context.resources.getStringArray(if (mode == Mode.FOUR) R.array.rules_four else R.array.rules_three) +
            context.resources.getStringArray(R.array.rules_common)
        for (entry in sections) {
            val parts = entry.split("|", limit = 2)
            content.addView(Widgets.text(context, Widgets.TEXT_NORMAL_SP + 2, bold = true, color = Color.parseColor("#2E7D32")).apply {
                text = parts[0]
                setPadding(0, dp(16f), 0, dp(4f))
            })
            if (parts.size > 1) {
                content.addView(Widgets.text(context, Widgets.TEXT_NORMAL_SP).apply {
                    text = parts[1]
                    setLineSpacing(0f, 1.2f)
                })
            }
        }
        var dialog: AlertDialog? = null
        val close = Widgets.button(context, context.getString(R.string.action_close), ButtonStyle.PRIMARY) { dialog?.dismiss() }
        spaced(close)
        content.addView(close)
        dialog = show(content)
    }
}
