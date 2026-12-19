package org.catrobat.catroid.ui.adapter

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import org.catrobat.catroid.R
import java.util.WeakHashMap

class FilesDragCallback(
    private val filesAdapter: FilesAdapter,
    private val parentItemCount: () -> Int,
    private val onOrderChanged: () -> Unit,
    private val canDropInto: (String, String?) -> Boolean = { _, _ -> false },
    private val onDropIntoFolder: (String, String?) -> Unit = { _, _ -> }
) : ItemTouchHelper.Callback() {

    private val originalBackgrounds = WeakHashMap<View, ColorStateList>()
    private var orderChanged = false
    private var draggedName: String? = null
    private var pendingTargetName: String? = null
    private var pendingIsParent = false
    private var hasPendingDrop = false
    private var highlightedView: View? = null
    private var highlightedBackground: ColorStateList? = null
    private var highlightedStrokeColor = 0
    private var highlightedStrokeWidth = 0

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

    override fun chooseDropTarget(
        selected: RecyclerView.ViewHolder,
        dropTargets: MutableList<RecyclerView.ViewHolder>,
        curX: Int,
        curY: Int
    ): RecyclerView.ViewHolder? {
        val centerY = curY + selected.itemView.height / 2f
        val offset = parentItemCount()
        for (target in dropTargets) {
            if (target === selected) continue
            val targetPosition = target.absoluteAdapterPosition
            if (targetPosition == RecyclerView.NO_POSITION) continue
            val isParent = targetPosition < offset
            if (!isParent && !filesAdapter.isFolderAt(targetPosition - offset)) continue
            val view = target.itemView
            if (view.height <= 0) continue
            val fraction = (centerY - view.top - view.translationY) / view.height
            if (fraction < 0f || fraction > 1f) continue
            val draggingDown = selected.absoluteAdapterPosition < targetPosition
            val farEdge = if (draggingDown) {
                fraction > MIDDLE_END
            } else {
                fraction < MIDDLE_START
            }
            if (!farEdge) return null
        }
        return super.chooseDropTarget(selected, dropTargets, curX, curY)
    }

    override fun onChildDraw(
        c: Canvas,
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        dX: Float,
        dY: Float,
        actionState: Int,
        isCurrentlyActive: Boolean
    ) {
        super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
        if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && isCurrentlyActive) {
            updateDropTarget(recyclerView, viewHolder, dY)
        }
    }

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
    }

    override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
        super.onSelectedChanged(viewHolder, actionState)
        if (viewHolder == null) return
        when (actionState) {
            ItemTouchHelper.ACTION_STATE_DRAG -> {
                orderChanged = false
                clearPendingDrop()
                val position = viewHolder.absoluteAdapterPosition - parentItemCount()
                draggedName = filesAdapter.fileNameAt(position)
                darken(viewHolder.itemView)
            }
            ItemTouchHelper.ACTION_STATE_IDLE -> {
                restore(viewHolder.itemView)
                clearHighlight()
            }
        }
    }

    override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
        super.clearView(recyclerView, viewHolder)
        restore(viewHolder.itemView)
        clearHighlight()
        val name = draggedName
        val drop = hasPendingDrop && name != null
        val targetName = if (pendingIsParent) null else pendingTargetName
        clearPendingDrop()
        draggedName = null
        if (drop && name != null) {
            orderChanged = false
            onDropIntoFolder(name, targetName)
        } else if (orderChanged) {
            orderChanged = false
            onOrderChanged()
        }
    }

    private fun updateDropTarget(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        dY: Float
    ) {
        val name = draggedName ?: return
        val draggedView = viewHolder.itemView
        val centerY = draggedView.top + dY + draggedView.height / 2f
        val offset = parentItemCount()
        var foundView: View? = null
        var foundName: String? = null
        var foundIsParent = false
        for (index in 0 until recyclerView.childCount) {
            val child = recyclerView.getChildAt(index)
            if (child === draggedView || child.height <= 0) continue
            val top = child.top + child.translationY
            if (centerY < top || centerY > top + child.height) continue
            val position = recyclerView.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION) continue
            val fraction = (centerY - top) / child.height
            if (fraction < MIDDLE_START || fraction > MIDDLE_END) continue
            if (position < offset) {
                foundView = child
                foundIsParent = true
            } else if (filesAdapter.isFolderAt(position - offset)) {
                val folderName = filesAdapter.fileNameAt(position - offset) ?: continue
                if (folderName == name) continue
                foundView = child
                foundName = folderName
            }
            break
        }
        if (foundView == null) {
            clearPendingDrop()
            return
        }
        if (hasPendingDrop && pendingIsParent == foundIsParent &&
            pendingTargetName == foundName && highlightedView === foundView
        ) {
            return
        }
        clearHighlight()
        hasPendingDrop = true
        pendingIsParent = foundIsParent
        pendingTargetName = foundName
        highlight(foundView, canDropInto(name, if (foundIsParent) null else foundName))
    }

    private fun highlight(view: View, allowed: Boolean) {
        val card = view as? MaterialCardView ?: return
        highlightedView = view
        highlightedBackground = card.cardBackgroundColor
        highlightedStrokeColor = card.strokeColor
        highlightedStrokeWidth = card.strokeWidth
        val color = ContextCompat.getColor(
            view.context,
            if (allowed) R.color.accent else R.color.red
        )
        val blended = ColorUtils.blendARGB(
            card.cardBackgroundColor.defaultColor,
            color,
            if (allowed) HIGHLIGHT_BLEND else BLOCKED_BLEND
        )
        card.setCardBackgroundColor(blended)
        card.strokeColor = color
        card.strokeWidth = (HIGHLIGHT_STROKE_DP * view.resources.displayMetrics.density).toInt()
    }

    private fun clearHighlight() {
        val view = highlightedView ?: return
        val card = view as? MaterialCardView
        if (card != null) {
            highlightedBackground?.let { card.setCardBackgroundColor(it) }
            card.strokeColor = highlightedStrokeColor
            card.strokeWidth = highlightedStrokeWidth
        }
        highlightedView = null
        highlightedBackground = null
    }

    private fun clearPendingDrop() {
        hasPendingDrop = false
        pendingIsParent = false
        pendingTargetName = null
        clearHighlight()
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
        private const val MIDDLE_START = 0.25f
        private const val MIDDLE_END = 0.75f
        private const val HIGHLIGHT_BLEND = 0.35f
        private const val BLOCKED_BLEND = 0.22f
        private const val HIGHLIGHT_STROKE_DP = 3f
    }
}
