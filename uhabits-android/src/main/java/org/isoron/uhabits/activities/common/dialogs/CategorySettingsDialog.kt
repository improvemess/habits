package org.isoron.uhabits.activities.common.dialogs

import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.utils.InterfaceUtils
import org.isoron.uhabits.utils.requestFocusWithKeyboard

/**
 * Everything that belongs to a category itself in one dialog (see #489): its name and what its
 * header shows (streak, score or neither). "Save" is only possible with a name that is not empty
 * and not used by another category; [onSaved] gets the name and the choice.
 */
fun showCategorySettingsDialog(
    context: Context,
    name: String,
    current: StreakDisplay,
    takenNames: List<String>,
    onSaved: (String, StreakDisplay) -> Unit
) {
    val pad = InterfaceUtils.dpToPixels(context, 24f).toInt()

    val input = EditText(context).apply {
        id = R.id.categoryNameInput
        inputType = InputType.TYPE_CLASS_TEXT
        setSingleLine(true)
        imeOptions = EditorInfo.IME_ACTION_DONE
        hint = context.getString(R.string.name)
        setText(name)
    }
    val options = listOf(StreakDisplay.STREAK, StreakDisplay.SCORE, StreakDisplay.NONE)
    // DEFAULT counts as the streak for a category
    val selected = if (current == StreakDisplay.DEFAULT) StreakDisplay.STREAK else current
    val group = RadioGroup(context).apply {
        orientation = RadioGroup.VERTICAL
        options.forEach { option ->
            addView(
                RadioButton(context).apply {
                    id = android.view.View.generateViewId()
                    tag = option
                    text = context.getString(
                        when (option) {
                            StreakDisplay.SCORE -> R.string.show_streak_score
                            StreakDisplay.NONE -> R.string.show_streak_none
                            else -> R.string.show_streak_streak
                        }
                    )
                    isChecked = option == selected
                }
            )
        }
    }
    val label = TextView(context).apply {
        text = context.getString(R.string.category_show_streak)
        setPadding(0, pad, 0, 0)
    }
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(pad, pad / 2, pad, 0)
        addView(input)
        addView(label)
        addView(group)
    }

    fun chosen(): StreakDisplay =
        group.findViewById<RadioButton>(group.checkedRadioButtonId)?.tag as? StreakDisplay ?: selected

    val dialog = AlertDialog.Builder(context)
        .setTitle(R.string.settings)
        .setView(content)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(R.string.save) { _, _ -> onSaved(input.text.toString().trim(), chosen()) }
        .create()

    fun validate() {
        val text = input.text.toString().trim()
        val taken = takenNames.any { it.equals(text, ignoreCase = true) }
        input.error = if (taken) context.getString(R.string.category_name_taken) else null
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = text.isNotEmpty() && !taken
    }
    input.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) = validate()
    })
    input.setOnEditorActionListener { _, actionId, _ ->
        if (actionId == EditorInfo.IME_ACTION_DONE && dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled) {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            true
        } else {
            false
        }
    }
    dialog.setOnShowListener { validate() }
    dialog.window?.setBackgroundDrawableResource(R.drawable.checkmark_dialog_bg)
    dialog.show()
    input.requestFocusWithKeyboard()
}

/**
 * The settings of the built-in "Other" category (see #547): only its name. An empty name brings
 * back the default one ([R.string.uncategorized]); a name of another category is not allowed.
 */
fun showOtherCategorySettingsDialog(
    context: Context,
    name: String,
    takenNames: List<String>,
    onSaved: (String) -> Unit
) {
    val pad = InterfaceUtils.dpToPixels(context, 24f).toInt()
    val input = EditText(context).apply {
        id = R.id.categoryNameInput
        inputType = InputType.TYPE_CLASS_TEXT
        setSingleLine(true)
        imeOptions = EditorInfo.IME_ACTION_DONE
        hint = context.getString(R.string.uncategorized)
        setText(name)
    }
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(pad, pad / 2, pad, 0)
        addView(input)
    }
    val dialog = AlertDialog.Builder(context)
        .setTitle(R.string.settings)
        .setView(content)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(R.string.save) { _, _ -> onSaved(input.text.toString().trim()) }
        .create()

    fun validate() {
        val text = input.text.toString().trim()
        val taken = takenNames.any { it.equals(text, ignoreCase = true) }
        input.error = if (taken) context.getString(R.string.category_name_taken) else null
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = !taken
    }
    input.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) = validate()
    })
    input.setOnEditorActionListener { _, actionId, _ ->
        if (actionId == EditorInfo.IME_ACTION_DONE && dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled) {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            true
        } else {
            false
        }
    }
    dialog.setOnShowListener { validate() }
    dialog.window?.setBackgroundDrawableResource(R.drawable.checkmark_dialog_bg)
    dialog.show()
    input.requestFocusWithKeyboard()
}
