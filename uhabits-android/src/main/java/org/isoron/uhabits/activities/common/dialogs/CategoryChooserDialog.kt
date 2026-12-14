package org.isoron.uhabits.activities.common.dialogs

import android.content.Context
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import org.isoron.uhabits.R

/**
 * Multi-select of the existing categories with "New category" at the end (see #418). Names of
 * new categories are returned like the others; creating them is up to the caller.
 */
fun showCategoryChooserDialog(
    context: Context,
    all: List<String>,
    checked: List<String>,
    onConfirmed: (List<String>) -> Unit
) {
    // Chosen names that are not stored yet (typed in "New category") are listed as well
    val names = all + checked.filter { name -> all.none { it.equals(name, ignoreCase = true) } }
    val picked = checked.toMutableList()
    val isChecked = BooleanArray(names.size) { i -> picked.any { it.equals(names[i], ignoreCase = true) } }
    AlertDialog.Builder(context)
        .setTitle(R.string.categorize)
        .setMultiChoiceItems(names.toTypedArray(), isChecked) { _, which, on ->
            val name = names[which]
            if (on) {
                picked.add(name)
            } else {
                picked.removeAll { it.equals(name, ignoreCase = true) }
            }
        }
        .setPositiveButton(android.R.string.ok) { _, _ -> onConfirmed(picked.toList()) }
        .setNeutralButton(R.string.category_new) { _, _ ->
            showNewCategoryPrompt(context, names, picked.toList(), all, onConfirmed)
        }
        .setNegativeButton(android.R.string.cancel, null)
        .show()
}

private fun showNewCategoryPrompt(
    context: Context,
    names: List<String>,
    chosen: List<String>,
    all: List<String>,
    onConfirmed: (List<String>) -> Unit
) {
    val input = EditText(context).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setSingleLine(true)
        imeOptions = EditorInfo.IME_ACTION_DONE
    }
    val pad = (24 * context.resources.displayMetrics.density).toInt()
    val content = FrameLayout(context).apply {
        setPadding(pad, pad / 2, pad, 0)
        addView(input)
    }
    AlertDialog.Builder(context)
        .setTitle(R.string.category_new)
        .setView(content)
        .setPositiveButton(android.R.string.ok) { _, _ ->
            val typed = input.text.trim().toString()
            // An existing name (in any spelling) is chosen instead of creating a twin
            val name = names.firstOrNull { it.equals(typed, ignoreCase = true) } ?: typed
            val result = if (name.isEmpty() || chosen.any { it.equals(name, ignoreCase = true) }) chosen else chosen + name
            showCategoryChooserDialog(context, all, result, onConfirmed)
        }
        .setNegativeButton(android.R.string.cancel) { _, _ -> showCategoryChooserDialog(context, all, chosen, onConfirmed) }
        .create()
        .also { dialog ->
            input.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
                    true
                } else {
                    false
                }
            }
        }
        .show()
}
