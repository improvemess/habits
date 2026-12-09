package org.isoron.uhabits.utils

import android.app.Dialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import java.lang.ref.WeakReference

var currentDialog: WeakReference<Dialog> = WeakReference(null)
var currentDialogFragment: WeakReference<DialogFragment> = WeakReference(null)

fun dismissCurrentDialog() {
    // The dialog may belong to an activity that is already gone: its window is detached and dismiss() throws
    try {
        currentDialog.get()?.dismiss()
    } catch (e: IllegalArgumentException) {
        // Nothing left to dismiss
    }
    currentDialog = WeakReference(null)
    currentDialogFragment.get()?.dismiss()
    currentDialogFragment = WeakReference(null)
}

fun Dialog.dismissCurrentAndShow() {
    dismissCurrentDialog()
    currentDialog = WeakReference(this)
    show()
}

fun DialogFragment.dismissCurrentAndShow(fragmentManager: FragmentManager, tag: String) {
    dismissCurrentDialog()
    currentDialogFragment = WeakReference(this)
    show(fragmentManager, tag)
    fragmentManager.executePendingTransactions()
}
