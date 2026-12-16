package org.catrobat.catroid.ui.adapter

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import java.util.WeakHashMap

class FilesDragCallback(
    private val filesAdapter: FilesAdapter,
    private val parentItemCount: () -> Int,
    private val onOrderChanged: () -> Unit
) : ItemTouchHelper.Callback() {

    private val originalBackgrounds = WeakHashMap<View, ColorStateList>()
    private var orderChanged = false

    override fun getMovementFlags(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder
    ): Int {
        if (filesAdapter.selectionMode) {
            return makeMovementFlags(0, 0)
        }
        val position = viewHolder.absoluteAdapterPosition
        if (position == RecyclerView.NO_POSITION || position < parentItemCount()) {
            return makeMovementFlags(0, 0)
        }
        return makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0)
    }

    override fun isLongPressDragEnabled(): Boolean = true

    override fun isItemViewSwipeEnabled(): Boolean = false

    override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
    ): Boolean {
        val offset = parentItemCount()
        val fromPosition = viewHolder.absoluteAdapterPosition - offset
        val toPosition = target.absoluteAdapterPosition - offset
        if (fromPosition < 0 || toPosition < 0) return false
        val moved = filesAdapter.moveItem(fromPosition, toPosition)
        if (moved) orderChanged = true
        return moved
    }

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
    }

    override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
        super.onSelectedChanged(viewHolder, actionState)
        if (viewHolder == null) return
        when (actionState) {
            ItemTouchHelper.ACTION_STATE_DRAG -> {
                orderChanged = false
                darken(viewHolder.itemView)
            }
            ItemTouchHelper.ACTION_STATE_IDLE -> restore(viewHolder.itemView)
        }
    }

    override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
        super.clearView(recyclerView, viewHolder)
        restore(viewHolder.itemView)
        if (orderChanged) {
            orderChanged = false
            onOrderChanged()
        }
    }

    private fun darken(view: View) {
        val card = view as? MaterialCardView ?: return
        val original = card.cardBackgroundColor
        originalBackgrounds[view] = original
        val darkened = ColorUtils.blendARGB(original.defaultColor, Color.BLACK, DRAG_DARKEN)
        card.setCardBackgroundColor(darkened)
    }

    private fun restore(view: View) {
        val original = originalBackgrounds.remove(view) ?: return
        (view as? MaterialCardView)?.setCardBackgroundColor(original)
    }

    companion object {
        private const val DRAG_DARKEN = 0.16f
    }
}
