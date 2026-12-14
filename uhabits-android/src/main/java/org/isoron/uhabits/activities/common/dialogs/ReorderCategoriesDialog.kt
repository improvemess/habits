package org.isoron.uhabits.activities.common.dialogs

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.isoron.uhabits.R

/**
 * A list of the category names that is reordered by dragging (see #412): press and hold a name,
 * then drag it to its new place. "OK" returns the names in the new order.
 */
fun showReorderCategoriesDialog(context: Context, names: List<String>, onConfirmed: (List<String>) -> Unit) {
    val items = names.toMutableList()
    val density = context.resources.displayMetrics.density
    val pad = (16 * density).toInt()

    val adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val view = TextView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                setPadding(pad, pad, pad, pad)
                textSize = 16f
                gravity = Gravity.CENTER_VERTICAL
                contentDescription = null
            }
            return object : RecyclerView.ViewHolder(view) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            (holder.itemView as TextView).text = "≡  " + items[position]
        }
    }

    val list = RecyclerView(context).apply {
        id = R.id.reorderCategoriesList
        layoutManager = LinearLayoutManager(context)
        this.adapter = adapter
        setPadding(pad / 2, pad / 2, pad / 2, 0)
    }
    ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
        override fun onMove(rv: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder): Boolean {
            val a = from.adapterPosition
            val b = to.adapterPosition
            if (a < 0 || b < 0) return false
            items.add(b, items.removeAt(a))
            adapter.notifyItemMoved(a, b)
            return true
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

        override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(viewHolder, actionState)
            viewHolder?.itemView?.alpha = if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) 0.6f else 1f
        }

        override fun clearView(rv: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(rv, viewHolder)
            viewHolder.itemView.alpha = 1f
        }
    }).attachToRecyclerView(list)

    AlertDialog.Builder(context)
        .setTitle(R.string.reorder_categories)
        .setMessage(R.string.reorder_categories_hint)
        .setView(list as View)
        .setPositiveButton(android.R.string.ok) { _, _ -> onConfirmed(items.toList()) }
        .setNegativeButton(android.R.string.cancel, null)
        .show()
}
