/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.ui.recyclerview.adapter

import android.animation.Animator
import android.animation.ValueAnimator
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.Drawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RectShape
import android.util.Log
import android.view.LayoutInflater
import android.graphics.Typeface
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator
import android.widget.AbsListView
import android.widget.AdapterView
import android.widget.AdapterView.OnItemLongClickListener
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.IntDef
import org.catrobat.catroid.common.Constants
import org.catrobat.catroid.R
import org.catrobat.catroid.codeanalysis.AiProjectAssistant
import org.catrobat.catroid.codeanalysis.AnalysisManager
import org.catrobat.catroid.codeanalysis.Severity
import org.catrobat.catroid.content.Script
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.content.bricks.Brick
import org.catrobat.catroid.content.bricks.Brick.BrickField
import org.catrobat.catroid.content.bricks.CompositeBrick
import org.catrobat.catroid.content.bricks.EmptyEventBrick
import org.catrobat.catroid.content.bricks.EndBrick
import org.catrobat.catroid.content.bricks.FormulaBrick
import org.catrobat.catroid.content.bricks.ListSelectorBrick
import org.catrobat.catroid.content.bricks.NoneBrick
import org.catrobat.catroid.content.bricks.ScriptBrick
import org.catrobat.catroid.content.bricks.GhostSuggestionBrick
import org.catrobat.catroid.content.bricks.SetParticleColorBrick
import org.catrobat.catroid.content.bricks.UserDefinedReceiverBrick
import org.catrobat.catroid.ui.BrickBackgrounds
import org.catrobat.catroid.ui.BrickLayout
import org.catrobat.catroid.ui.dragndrop.BrickAdapterInterface
import org.catrobat.catroid.ui.dragndrop.BrickListView
import org.catrobat.catroid.ui.recyclerview.adapter.draganddrop.ViewStateManager
import org.catrobat.catroid.ui.recyclerview.adapter.multiselection.MultiSelectionManager
import org.catrobat.catroid.ui.recyclerview.util.IndentedBrickLayout
import java.util.ArrayList
import java.util.Collections
import java.util.IdentityHashMap

class BrickAdapter(val sprite: Sprite) :
    BaseAdapter(),
    BrickAdapterInterface,
    AdapterView.OnItemClickListener,
    OnItemLongClickListener {
    @Retention(AnnotationRetention.SOURCE)
    @IntDef(NONE, ALL, SCRIPTS_ONLY, CONNECTED_ONLY)
    internal annotation class CheckBoxMode

    interface OnScriptChangedListener {
        fun onScriptChanged()
    }

    private var scriptChangedListener: OnScriptChangedListener? = null

    fun setOnScriptChangedListener(listener: OnScriptChangedListener?) {
        this.scriptChangedListener = listener
    }

    @CheckBoxMode
    private var checkBoxMode = NONE

    private var scripts: MutableList<Script> = ArrayList()
    private var firstConnectedItem = -1
    private var lastConnectedItem = -1

    private val selectionManager = MultiSelectionManager()
    private val viewStateManager = ViewStateManager()

    private var onItemClickListener: OnBrickClickListener? = null
    private var selectionListener: SelectionListener? = null

    val items: MutableList<Brick> = ArrayList()
    private val brickSoftStates = IdentityHashMap<Brick, Int>()

    private var useIndentationCached: Boolean? = null

    private var dataVersion = 0L

    private var collapseAnimating = false

    fun refreshBrickViews() {
        dataVersion++
        notifyDataSetChanged()
    }

    init {
        updateItems(sprite)
    }

    companion object {
        const val DISABLED_BRICK_ALPHA = .8f
        const val NONE = 0
        const val ALL = 1
        const val SCRIPTS_ONLY = 2
        const val CONNECTED_ONLY = 3

        @JvmStatic
        fun colorAsCommentedOut(background: Drawable) {
            val matrix = ColorMatrix()
            matrix.setSaturation(0f)
            val filter = ColorMatrixColorFilter(matrix)
            background.mutate()
            background.colorFilter = filter
        }
    }

    fun setOnItemClickListener(onItemClickListener: OnBrickClickListener?) {
        this.onItemClickListener = onItemClickListener
    }

    fun setSelectionListener(selectionListener: SelectionListener?) {
        this.selectionListener = selectionListener
    }

    fun setCheckBoxMode(checkBoxMode: Int) {
        this.checkBoxMode = checkBoxMode
        notifyDataSetChanged()
    }

    fun updateItems(sprite: Sprite?) {
        sprite?.scriptList?.let { scripts = it }
        updateItemsFromCurrentScripts()
    }

    private fun updateItemsFromCurrentScripts() {
        items.clear()
        sprite.removeAllEmptyScriptBricks()

        val tempItems = ArrayList<Brick>()
        for (script in scripts) {
            script.setParents()
            script.addToFlatList(tempItems)
        }

        val visibleBricks = tempItems.filter { isBrickVisibleInCollapsedHierarchy(it) }
        items.addAll(visibleBricks)

        val aiEnabled = android.preference.PreferenceManager.getDefaultSharedPreferences(org.catrobat.catroid.CatroidApplication.getAppContext())
            .getBoolean("setting_ai_assistant", false)
        if (AiProjectAssistant.isLoaded() && aiEnabled) {
            for (script in scripts) {
                if (script.brickList.isEmpty()) continue
                val predictions = AiProjectAssistant.predictNext(script, 2)
                if (predictions.isEmpty()) continue
                val scriptBrickSet = mutableSetOf<Brick>()
                val flatBricks = ArrayList<Brick>()
                script.addToFlatList(flatBricks)
                scriptBrickSet.addAll(flatBricks)
                var lastIdx = -1
                for (i in items.indices) {
                    if (items[i] in scriptBrickSet) {
                        lastIdx = i
                    }
                }
                if (lastIdx >= 0) {
                    var offset = 1
                    for (s in predictions) {
                        items.add(lastIdx + offset, GhostSuggestionBrick(script, s))
                        offset++
                    }
                }
            }

            for (script in scripts) {
                val flatBricks = ArrayList<Brick>()
                script.addToFlatList(flatBricks)
                val compositeBricks = flatBricks.filter { it is org.catrobat.catroid.content.bricks.CompositeBrick && it.nestedBricks.isNotEmpty() }
                for (composite in compositeBricks) {
                    val predictions = AiProjectAssistant.predictNext(script, 1, composite)
                    if (predictions.isEmpty()) continue
                    val compIdx = items.indexOfFirst { it === composite }
                    if (compIdx >= 0) {
                        var depth = 0
                        for (s in predictions) {
                            items.add(compIdx + 1 + depth, GhostSuggestionBrick(script, s, composite.brickID))
                            depth++
                        }
                    }
                }
            }
        }

        val stateIterator = brickSoftStates.keys.iterator()
        while (stateIterator.hasNext()) {
            if (stateIterator.next() !in items) {
                stateIterator.remove()
            }
        }

        notifyDataSetChanged()
        scriptChangedListener?.onScriptChanged()
    }

    private fun isBrickVisibleInCollapsedHierarchy(brick: Brick): Boolean {
        var currentParent = brick.parent
        while (currentParent != null) {
            if (org.catrobat.catroid.utils.BrickCollapseManager.isCollapsed(currentParent)) {
                return false
            }
            currentParent = currentParent.parent
        }
        return true
    }


    private class CollapseChild(
        val view: View,
        val inner: View,
        val startHeight: Int,
        val startTop: Int
    )

    private fun isDescendantOf(brick: Brick, ancestor: Brick): Boolean {
        var current = brick.parent
        while (current != null) {
            if (current === ancestor) return true
            current = current.parent
        }
        return false
    }

    private fun descendantPositions(ancestor: Brick, ancestorPosition: Int): List<Int> {
        val positions = ArrayList<Int>()
        var hasRealDescendant = false
        for (index in ancestorPosition + 1 until items.size) {
            val brick = items[index]
            if (brick is GhostSuggestionBrick) {
                positions.add(index)
                continue
            }
            if (!isDescendantOf(brick, ancestor)) break
            hasRealDescendant = true
            positions.add(index)
        }
        return if (hasRealDescendant) positions else emptyList()
    }

    private fun findBrickListView(view: View): BrickListView? {
        var current: View? = view
        while (current != null) {
            if (current is BrickListView) return current
            current = current.parent as? View
        }
        return null
    }

    private fun childForPosition(listView: BrickListView, position: Int, brick: Brick): View? {
        val child = listView.getChildAt(position - listView.firstVisiblePosition) ?: return null
        return if (child.tag === brick) child else null
    }

    private fun animateCollapseToggle(item: CompositeBrick, toggleView: View) {
        if (collapseAnimating) return
        val listView = findBrickListView(toggleView)
        val parentPosition = items.indexOfFirst { it === item }
        if (listView == null || parentPosition < 0) {
            org.catrobat.catroid.utils.BrickCollapseManager.toggleCollapsed(item)
            updateItemsFromCurrentScripts()
            return
        }
        val expanding = org.catrobat.catroid.utils.BrickCollapseManager.isCollapsed(item)
        if (!expanding && descendantPositions(item, parentPosition).isEmpty()) {
            org.catrobat.catroid.utils.BrickCollapseManager.toggleCollapsed(item)
            updateItemsFromCurrentScripts()
            return
        }
        collapseAnimating = true
        listView.collapseAnimationRunning = true
        listView.smoothScrollBy(0, 0)
        if (expanding) {
            org.catrobat.catroid.utils.BrickCollapseManager.toggleCollapsed(item)
            updateItemsFromCurrentScripts()
            val observer = listView.viewTreeObserver
            observer.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    if (observer.isAlive) observer.removeOnGlobalLayoutListener(this)
                    if (!startCollapseAnimation(listView, item, true)) {
                        collapseAnimating = false
                        listView.collapseAnimationRunning = false
                    }
                }
            })
        } else if (!startCollapseAnimation(listView, item, false)) {
            collapseAnimating = false
            listView.collapseAnimationRunning = false
            org.catrobat.catroid.utils.BrickCollapseManager.toggleCollapsed(item)
            updateItemsFromCurrentScripts()
        }
    }

    private fun startCollapseAnimation(
        listView: BrickListView,
        item: CompositeBrick,
        expanding: Boolean
    ): Boolean {
        val parentPosition = items.indexOfFirst { it === item }
        if (parentPosition < 0) return false
        val parentChild = childForPosition(listView, parentPosition, item) ?: return false
        val children = ArrayList<CollapseChild>()
        for (position in descendantPositions(item, parentPosition)) {
            val brick = items[position]
            val child = childForPosition(listView, position, brick) ?: continue
            if (child.height <= 0) continue
            val inner = if (child is IndentedBrickLayout && child.childCount == 1) {
                child.getChildAt(0)
            } else {
                child
            }
            children.add(CollapseChild(child, inner, child.height, child.top))
        }
        if (children.isEmpty()) return false

        val divider = listView.dividerHeight
        val finalHeight = maxOf(0, -divider)
        val parentTop = parentChild.top
        val parentBottom = parentChild.bottom
        val originalClipChildren = listView.clipChildren
        val originalClipToPadding = listView.clipToPadding
        listView.clipChildren = false
        listView.clipToPadding = false
        for (child in children) {
            (child.view as? ViewGroup)?.clipChildren = false
        }
        parentChild.translationZ = 24f * listView.resources.displayMetrics.density

        fun applyFraction(fraction: Float) {
            var predictedTop = parentBottom + divider
            for (child in children) {
                val height = (child.startHeight + (finalHeight - child.startHeight) * fraction).toInt()
                val layoutParams = child.view.layoutParams
                if (layoutParams != null) {
                    layoutParams.height = height
                    child.view.layoutParams = layoutParams
                }
                val visualTop = child.startTop + (parentTop - child.startTop) * fraction
                child.inner.translationY = visualTop - predictedTop
                predictedTop += height + divider
            }
            listView.requestLayout()
        }

        var cancelled = false
        val animator = if (expanding) {
            ValueAnimator.ofFloat(1f, 0f)
        } else {
            ValueAnimator.ofFloat(0f, 1f)
        }
        animator.duration = 300L
        animator.interpolator = DecelerateInterpolator()
        animator.addUpdateListener { applyFraction(it.animatedValue as Float) }
        animator.addListener(object : Animator.AnimatorListener {
            override fun onAnimationStart(animation: Animator) = Unit
            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }
            override fun onAnimationRepeat(animation: Animator) = Unit
            override fun onAnimationEnd(animation: Animator) {
                for (child in children) {
                    val layoutParams = child.view.layoutParams
                    if (layoutParams != null) {
                        layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                        child.view.layoutParams = layoutParams
                    }
                    child.inner.translationY = 0f
                    (child.view as? ViewGroup)?.clipChildren = true
                }
                parentChild.translationZ = 0f
                listView.clipChildren = originalClipChildren
                listView.clipToPadding = originalClipToPadding
                collapseAnimating = false
                listView.collapseAnimationRunning = false
                if (!expanding && !cancelled) {
                    org.catrobat.catroid.utils.BrickCollapseManager.toggleCollapsed(item)
                    updateItemsFromCurrentScripts()
                } else {
                    listView.requestLayout()
                }
            }
        })
        if (expanding) applyFraction(1f)
        animator.start()
        return true
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val item = items[position]

        if (item is SetParticleColorBrick) {
            val colorFormula = item.getFormulaWithBrickField(BrickField.COLOR, true)
                ?: return createUnknownView("NoneBrick", parent).also { it.tag = item }
        }
        val scrapLp = convertView?.layoutParams
        if (scrapLp != null && scrapLp !is AbsListView.LayoutParams) {
            Log.e(
                "BrickAdapter",
                "BAD SCRAP LP item=${item.javaClass.simpleName} view=${convertView!!.javaClass.simpleName} " +
                    "lp=${scrapLp.javaClass.simpleName} tagMatch=${convertView.tag === item} " +
                    "parent=${convertView.parent?.javaClass?.simpleName}"
            )
            convertView.layoutParams = AbsListView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            convertView.tag = item
            return convertView
        }
        val useIndentation = getUseIndentation(parent.context)
        val depth = if (useIndentation) getBrickDepth(item) else 0

        val reusableChild: View? = when {
            item is GhostSuggestionBrick -> null
            convertView == null || convertView.tag !== item -> null
            convertView.getTag(R.id.brick_view_data_version) as? Long != dataVersion -> null
            convertView is IndentedBrickLayout ->
                if (convertView.childCount == 1) convertView.getChildAt(0) else null
            depth <= 0 -> convertView
            else -> null
        }
        val itemView: View =
            if (reusableChild != null) {
                if (item is FormulaBrick && item.view === reusableChild) {
                    item.refreshFormulaViews()
                }
                reusableChild
            } else try {
                item.getView(parent.context)
            } catch (e: Exception) {
                Log.e("BrickAdapter", "Failed to render ${item.javaClass.name}", e)
                createUnknownView(item.javaClass.name, parent)
            }
        itemView.tag = item
        itemView.setTag(R.id.brick_view_data_version, dataVersion)

        val topGapDp = when {
            item !is ScriptBrick || position == 0 -> 0
            Constants.SOFT_BRICK_BACKGROUNDS == 1 -> 18
            else -> 12
        }
        itemView.setPadding(
            itemView.paddingLeft,
            (topGapDp * parent.context.resources.displayMetrics.density).toInt(),
            itemView.paddingRight,
            itemView.paddingBottom
        )

        clearHighlights(itemView as ViewGroup)

        val result = AnalysisManager.getResultFor(item)
        if (result != null && !item.isCommentedOut) {
            applyHighlight(itemView, result.severity)
        }

        itemView.visibility =
            if (viewStateManager.isVisible(position)) View.VISIBLE else View.INVISIBLE

        val baseAlpha = if (viewStateManager.isEnabled(position)) 1F else DISABLED_BRICK_ALPHA

        if (item !is GhostSuggestionBrick) {
            itemView.alpha = baseAlpha
        }

        var brickViewContainer: View? = itemView.getChildAt(1)
        if (brickViewContainer?.tag == "toggle_wrapper" && brickViewContainer is ViewGroup) {
            brickViewContainer = brickViewContainer.getChildAt(0)
        }
        if (item is UserDefinedReceiverBrick) {
            brickViewContainer = (brickViewContainer as? ViewGroup)?.getChildAt(0)
        }

        val scriptId = org.catrobat.catroid.collab.CollabGuards.scriptIdOf(item)
        val locker = if (scriptId.isNotEmpty()) org.catrobat.catroid.collab.ScriptLockManager.lockerOf(scriptId) else null
        val density = parent.context.resources.displayMetrics.density

        if (locker != null) {
            itemView.alpha = baseAlpha * 0.72f
            val color = org.catrobat.catroid.collab.PresenceColors.colorInt(locker.colorHue)
            brickViewContainer?.foreground = org.catrobat.catroid.collab.PresenceBorderDrawable(listOf(color), density)
        } else if (scriptId.isNotEmpty() && org.catrobat.catroid.collab.ScriptLockManager.isHeldByMe(scriptId)) {
            itemView.alpha = baseAlpha
            val myColor = org.catrobat.catroid.collab.PresenceColors.colorInt(org.catrobat.catroid.collab.PresenceRenderer.myHue)
            brickViewContainer?.foreground = org.catrobat.catroid.collab.PresenceBorderDrawable(listOf(myColor), density)
        } else {
            if (brickViewContainer?.foreground is org.catrobat.catroid.collab.PresenceBorderDrawable) {
                brickViewContainer?.foreground = null
            }
        }

        fun findBrickLayout(view: View?): BrickLayout? {
            if (view is BrickLayout) {
                return view
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) {
                    val found = findBrickLayout(view.getChildAt(index))
                    if (found != null) {
                        return found
                    }
                }
            }
            return null
        }
        findBrickLayout(itemView)?.let { brickLayout ->
            fun neighbourItem(from: Int, step: Int): Brick? {
                var index = from
                while (index in items.indices) {
                    val neighbour = items[index]
                    if (neighbour !is GhostSuggestionBrick) {
                        return neighbour
                    }
                    index += step
                }
                return null
            }
            fun neighbourDepth(neighbour: Brick?): Int? {
                return neighbour?.let { if (useIndentation) getBrickDepth(it) else 0 }
            }
            val excluded = item is GhostSuggestionBrick || item is NoneBrick ||
                item is EmptyEventBrick || item.javaClass.simpleName == "NoteBrick"
            if (excluded) {
                brickSoftStates.remove(item)
                BrickBackgrounds.applyDefaultSoftBackground(brickLayout)
            } else {
                val previousItem = neighbourItem(position - 1, -1)
                val nextItem = neighbourItem(position + 1, 1)
                val previousDepth = neighbourDepth(previousItem)
                val nextDepth = neighbourDepth(nextItem)
                val topNotch = item !is ScriptBrick && previousItem != null &&
                    previousItem !is EmptyEventBrick && previousItem !is NoneBrick &&
                    previousDepth == depth
                val bottomTail = nextItem != null && nextItem !is ScriptBrick &&
                    nextItem !is NoneBrick && nextDepth == depth
                val state = (if (topNotch) 1 else 0) or (if (bottomTail) 2 else 0)
                val previousState = brickSoftStates[item]
                if (previousState != null && previousState != state) {
                    BrickBackgrounds.applyConnectionStateAnimated(
                        brickLayout, topNotch, bottomTail,
                        (previousState and 1) != 0, (previousState and 2) != 0
                    )
                } else {
                    BrickBackgrounds.applyConnectionState(brickLayout, topNotch, bottomTail)
                }
                brickSoftStates[item] = state
            }
        }

        val background = brickViewContainer?.background
        if (background != null) {
            if (item.isCommentedOut || item is EmptyEventBrick) {
                colorAsCommentedOut(background)
            } else if (item.isLocked) {
                colorAsCommentedOut(background)
            } else {
                background.clearColorFilter()
            }
        }

        if (item is CompositeBrick) {
            val itemViewViewGroup = itemView
            if (itemViewViewGroup != null) {
                val isCollapsed = org.catrobat.catroid.utils.BrickCollapseManager.isCollapsed(item)
                val density = parent.context.resources.displayMetrics.density

                var toggleWrapper = itemViewViewGroup.findViewWithTag<android.widget.RelativeLayout>("toggle_wrapper")

                if (toggleWrapper == null) {
                    val originalContainer = itemViewViewGroup.getChildAt(1)

                    originalContainer.setPadding(
                        originalContainer.paddingLeft,
                        originalContainer.paddingTop,
                        originalContainer.paddingRight + (42 * density).toInt(),
                        originalContainer.paddingBottom
                    )

                    toggleWrapper = android.widget.RelativeLayout(parent.context).apply {
                        tag = "toggle_wrapper"
                        layoutParams = originalContainer.layoutParams
                            ?: android.widget.RelativeLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            )
                    }

                    itemViewViewGroup.removeViewAt(1)

                    originalContainer.layoutParams = android.widget.RelativeLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )

                    val toggleView = TextView(parent.context).apply {
                        tag = "collapse_toggle"
                        textSize = 16f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER

                        layoutParams = android.widget.RelativeLayout.LayoutParams(
                            (70 * density).toInt(),
                            ViewGroup.LayoutParams.MATCH_PARENT
                        ).apply {
                            addRule(android.widget.RelativeLayout.ALIGN_PARENT_RIGHT)
                            addRule(android.widget.RelativeLayout.CENTER_VERTICAL)
                        }

                        setOnClickListener {
                            animateCollapseToggle(item, it)
                        }
                    }

                    toggleWrapper.addView(originalContainer)
                    toggleWrapper.addView(toggleView)

                    itemViewViewGroup.addView(toggleWrapper, 1)
                }

                val toggleBtn = toggleWrapper.findViewWithTag<TextView>("collapse_toggle")
                toggleBtn?.text = if (isCollapsed) "[＋]" else "[－]"

                itemView.alpha = if (isCollapsed) baseAlpha * 0.82f else baseAlpha
            }
        }

        checkBoxClickListener(item, itemView, position)
        item.checkBox?.isChecked = selectionManager.isPositionSelected(position)
        item.checkBox?.isEnabled = viewStateManager.isEnabled(position)

        val depthForWrapper = depth

        if (useIndentation && depthForWrapper > 0) {
            val existingParent = itemView.parent
            if (existingParent is IndentedBrickLayout) {
                existingParent.setDepth(depthForWrapper)
                existingParent.tag = item
                existingParent.setTag(R.id.brick_view_data_version, dataVersion)
                return sanitizeListViewReturn(existingParent)
            } else {
                (existingParent as? ViewGroup)?.removeView(itemView)

                val indentedLayout = IndentedBrickLayout(parent.context, depthForWrapper)
                indentedLayout.addView(
                    itemView,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                val parentWidth = if (parent.width > 0) parent.width else parent.resources.displayMetrics.widthPixels
                val widthSpec = View.MeasureSpec.makeMeasureSpec(parentWidth, View.MeasureSpec.EXACTLY)
                val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                indentedLayout.measure(widthSpec, heightSpec)
                indentedLayout.layout(0, 0, indentedLayout.measuredWidth, indentedLayout.measuredHeight)

                indentedLayout.tag = item
                indentedLayout.setTag(R.id.brick_view_data_version, dataVersion)
                return sanitizeListViewReturn(indentedLayout)
            }
        }

        val existingParent = itemView.parent
        if (existingParent is IndentedBrickLayout) {
            existingParent.removeView(itemView)
            itemView.layoutParams = AbsListView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        itemView.tag = item
        return sanitizeListViewReturn(itemView)
    }

    private fun sanitizeListViewReturn(view: View): View {
        val lp = view.layoutParams
        if (lp != null && lp !is AbsListView.LayoutParams) {
            view.layoutParams = AbsListView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        return view
    }

    private fun findFirstTextView(view: View): TextView? {
        if (view is TextView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i)
                val result = findFirstTextView(child)
                if (result != null) return result
            }
        }
        return null
    }

    private fun clearHighlights(group: ViewGroup) {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i) ?: continue
            if (child is TextView) {
                child.foreground = null
            } else if (child is ViewGroup) {
                clearHighlights(child)
            }
        }
    }

    private fun applyHighlight(group: ViewGroup, severity: Severity) {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i) ?: continue
            if (child is TextView) {
                val color = if (severity == Severity.ERROR) 0xFFFF4444.toInt() else 0xFFFFBB33.toInt()

                val underline = object : ShapeDrawable(RectShape()) {
                    init {
                        paint.color = color
                    }

                    override fun draw(canvas: android.graphics.Canvas) {
                        val b = bounds
                        canvas.drawRect(
                            b.left.toFloat(),
                            (b.bottom - (2f * group.context.resources.displayMetrics.density)),
                            b.right.toFloat(),
                            b.bottom.toFloat(),
                            paint
                        )
                    }
                }
                child.foreground = underline
            } else if (child is ViewGroup) {
                applyHighlight(child, severity)
            }
        }
    }

    private fun createUnknownView(className: String, container: ViewGroup): View {
        val brickView = LayoutInflater.from(container.context).inflate(R.layout.brick_none, container, false)

        return brickView
    }


    private fun checkBoxClickListener(item: Brick, itemView: ViewGroup, position: Int) {
        item.checkBox?.setOnClickListener { onCheckBoxClick(position) }
        when (checkBoxMode) {
            NONE -> handleCheckBoxModeNone(item)
            CONNECTED_ONLY -> handleCheckBoxModeConnectedOnly(item, itemView, position)
            ALL -> handleCheckBoxModeAll(item)
            SCRIPTS_ONLY -> handleCheckBoxModeScriptsOnly(item)
        }
    }

    private fun handleCheckBoxModeScriptsOnly(item: Brick) {
        val isScriptBrick = item is ScriptBrick
        item.checkBox?.visibility = if (isScriptBrick) View.VISIBLE else View.GONE
        item.disableSpinners()
    }

    private fun handleCheckBoxModeAll(item: Brick) {
        item.checkBox?.visibility = View.VISIBLE
        item.disableSpinners()
    }

    private fun handleCheckBoxModeNone(item: Brick) {
        item.checkBox?.visibility = View.GONE
        if (item.isLocked) {
            item.disableSpinners()
            return
        }
        if (ProjectManager.getInstance().currentProject?.isProtectedProject == true) {
            item.disableSpinners()
            return
        }
        if (item is FormulaBrick) {
            item.setClickListeners()
        } else if (item is ListSelectorBrick) {
            item.setClickListeners()
        }
    }

    private fun handleCheckBoxModeConnectedOnly(item: Brick, itemView: ViewGroup, position: Int) {
        if (item is UserDefinedReceiverBrick) {
            viewStateManager.setEnabled(false, position)
            itemView.alpha = DISABLED_BRICK_ALPHA
        }
        item.checkBox?.visibility = View.VISIBLE
        item.disableSpinners()
    }

    override fun onItemClick(parent: AdapterView<*>?, view: View, position: Int, id: Long) {
        if (checkBoxMode == NONE) {
            val item = items[position]
            if (item is GhostSuggestionBrick) return
            onItemClickListener?.onBrickClick(item, position)
        }
    }

    override fun onItemLongClick(
        parent: AdapterView<*>?,
        view: View,
        position: Int,
        id: Long
    ): Boolean {
        if (checkBoxMode == NONE) {
            val item = items[position]
            if (item is GhostSuggestionBrick) return false
            onItemClickListener?.onBrickLongClick(item, position)
            return true
        }
        return false
    }

    private fun onCheckBoxClick(position: Int) {
        val selected = !selectionManager.isPositionSelected(position)
        setSelectionTo(selected, position)
        selectionListener?.onSelectionChanged(selectionManager.selectedPositions.size)
        notifyDataSetChanged()
    }

    private fun setSelectionTo(selected: Boolean, position: Int) {
        val item = items[position]

        if (item is GhostSuggestionBrick) return

        val flatItems: List<Brick> = ArrayList()
        item.addToFlatList(flatItems)

        val scriptSelected = item is ScriptBrick
        var adapterPosition = -1

        if (selected && noConnectedItemsSelected()) {
            firstConnectedItem = position - 1
            lastConnectedItem = position + 1
        }

        for (i in flatItems.indices) {
            adapterPosition = items.indexOf(flatItems[i])
            if (adapterPosition < 0) continue
            selectionManager.setSelectionTo(selected, adapterPosition)
            if (i > 0) {
                viewStateManager.setEnabled(!selected, adapterPosition)
            }
        }

        if (checkBoxMode == CONNECTED_ONLY) {
            val firstFlatListPosition = items.indexOf(flatItems[0])
            updateConnectedItems(
                position,
                firstFlatListPosition,
                adapterPosition,
                selected,
                scriptSelected
            )
        }
    }

    private fun updateConnectedItems(
        selectedPosition: Int,
        firstFlatListPosition: Int,
        lastFlatListPosition: Int,
        selected: Boolean,
        scriptSelected: Boolean
    ) {
        if (selected) {
            if (lastFlatListPosition >= lastConnectedItem) {
                lastConnectedItem = lastFlatListPosition + 1
            }
            if (firstFlatListPosition <= firstConnectedItem) {
                firstConnectedItem = firstFlatListPosition - 1
            }
        } else {
            if (selectedPosition == firstConnectedItem + 1) {
                firstConnectedItem = firstFlatListPosition
            }
            if (selectedPosition == lastConnectedItem - 1) {
                lastConnectedItem = firstFlatListPosition
            }
            if (selectionManager.selectedPositions.isEmpty()) {
                clearConnectedItems()
            }
        }
        for (brickPosition in items.indices) {
            viewStateManager.setEnabled(
                selectableForCopy(brickPosition, scriptSelected),
                brickPosition
            )
        }
    }

    private fun selectableForCopy(brickPosition: Int, scriptSelected: Boolean): Boolean =
        noConnectedItemsSelected() || isItemWithinConnectedRange(
            brickPosition,
            scriptSelected
        ) && !isItemOfNewScript(brickPosition, scriptSelected)

    private fun isItemWithinConnectedRange(brickPosition: Int, scriptSelected: Boolean): Boolean {
        return brickPosition >= firstConnectedItem && brickPosition <= firstConnectedItem + 1 ||
            brickPosition <= lastConnectedItem && brickPosition >= lastConnectedItem - 1 && !scriptSelected
    }

    private fun isItemOfNewScript(brickPosition: Int, scriptSelected: Boolean): Boolean {
        return lastConnectedItem == brickPosition && items[brickPosition] is ScriptBrick ||
            scriptSelected && brickPosition <= firstConnectedItem
    }

    private fun noConnectedItemsSelected(): Boolean =
        firstConnectedItem == -1 && lastConnectedItem == -1

    private fun clearConnectedItems() {
        firstConnectedItem = -1
        lastConnectedItem = -1
    }

    val selectedItems: List<Brick>
        get() {
            val selectedItems: MutableList<Brick> = ArrayList()
            for (position in selectionManager.selectedPositions) {
                if (position in items.indices) {
                    selectedItems.add(items[position])
                }
            }
            return selectedItems
        }

    fun clearSelection() {
        selectionManager.clearSelection()
        viewStateManager.clearDisabledPositions()
        clearConnectedItems()
        notifyDataSetChanged()
    }

    override fun setItemVisible(position: Int, visible: Boolean) {
        viewStateManager.setVisible(position, visible)
    }

    override fun setAllPositionsVisible() {
        viewStateManager.setAllPositionsVisible()
    }

    fun selectAllCommentedOutBricks() {
        for (i in items.indices) {
            setSelectionTo(items[i].isCommentedOut, i)
        }
        notifyDataSetChanged()
    }

    fun addItem(position: Int, item: Brick?): Boolean {
        var added = false
        item?.let {
            if (position < 0 || position > items.size) return false
            if (position > 0 && items.getOrNull(position - 1)?.isLocked == true) {
                return false
            }
            items.add(position, it)
            added = true
        }
        notifyDataSetChanged()
        return added
    }

    override fun getItem(position: Int): Brick = items[position]

    fun findByHash(hashCode: Int): Brick? {
        for (item in items) {
            if (item.hashCode() == hashCode) {
                return item
            }
        }
        return null
    }

    override fun removeItems(items: List<Brick>): Boolean {
        if (this.items.removeAll(items)) {
            notifyDataSetChanged()
            return true
        }
        return false
    }

    private fun getUseIndentation(context: android.content.Context): Boolean {
        if (useIndentationCached == null) {
            val prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(context)
            useIndentationCached = prefs.getBoolean("pref_enable_brick_indentation", false)
        }
        return useIndentationCached!!
    }

    override fun notifyDataSetChanged() {
        useIndentationCached = null
        super.notifyDataSetChanged()
    }

    override fun getPosition(brick: Brick?): Int = items.indexOf(brick)

    override fun restoreItemsFromModel() {
        updateItemsFromCurrentScripts()
    }

    override fun onItemMove(sourcePosition: Int, targetPosition: Int): Boolean {
        if (sourcePosition < 0 || sourcePosition >= items.size) return false
        if (targetPosition < 0 || targetPosition >= items.size) return false

        val source = items[sourcePosition]
        val target = items[targetPosition]
        if (source is GhostSuggestionBrick || target is GhostSuggestionBrick) return false
        if (source.isLocked || target.isLocked) return false
        if (source !is ScriptBrick && targetPosition == 0) {
            return false
        }
        if (source !is EndBrick && source.allParts.contains(items[targetPosition])) {
            return false
        }
        Collections.swap(items, sourcePosition, targetPosition)
        return true
    }

    private fun getParentBrickInDragAndDropList(
        brickAboveTarget: Brick,
        enclosureBrick: Brick
    ): Pair<Brick, Int>? {

        if (brickAboveTarget == enclosureBrick) {
            return brickAboveTarget to 0
        }

        var brickInEnclosure = brickAboveTarget
        while (brickInEnclosure.parent !== null &&
            brickInEnclosure.parent !in enclosureBrick.allParts &&
            brickInEnclosure !in enclosureBrick.dragAndDropTargetList
        ) {

            brickInEnclosure = brickInEnclosure.parent
        }

        if (brickInEnclosure.parent !== enclosureBrick &&
            brickInEnclosure !in enclosureBrick.dragAndDropTargetList
        ) {
            return null
        }

        return brickInEnclosure to
            enclosureBrick.dragAndDropTargetList.indexOf(brickInEnclosure) + 1
    }

    private fun moveEndIntoExtendedSection(
        position: Int,
        endBrick: Brick,
        brickAboveTargetPosition: Brick
    ): Boolean {
        var tmpParent = brickAboveTargetPosition
        val firstPart = endBrick.parent
        while (tmpParent.parent != null) {
            if (tmpParent is CompositeBrick) {
                moveItemTo(position, firstPart)
                return true
            }
            tmpParent = tmpParent.parent
            if (tmpParent !is CompositeBrick || tmpParent == firstPart.parent) {
                break
            }
        }
        return false
    }

    private fun moveEndTo(position: Int, endBrick: Brick, brickAboveTargetPosition: Brick) {
        if (endBrick.script !== brickAboveTargetPosition.script) {
            return
        }

        var startBrick = endBrick.parent
        var enclosure = (startBrick as CompositeBrick).nestedBricks
        if (startBrick.hasSecondaryList()) {
            enclosure = startBrick.secondaryNestedBricks
            startBrick = startBrick.allParts[1]
        }

        val (parentOfBrickAboveTargetPosition, destinationPosition) =
            getParentBrickInDragAndDropList(brickAboveTargetPosition, startBrick)
                ?: (null to 0)

        val indexStartBrick = getPosition(startBrick)
        if (getPosition(brickAboveTargetPosition) + 1 < indexStartBrick) {
            return
        }

        if (parentOfBrickAboveTargetPosition == null) {
            if (moveEndIntoExtendedSection(position, endBrick, brickAboveTargetPosition)) {
                return
            }

            var (outsideParent, outPosition) =
                getParentBrickInDragAndDropList(
                    brickAboveTargetPosition,
                    endBrick.parent.parent
                )
                    ?: return
            outsideParent = outsideParent.parent

            val startIndex =
                outsideParent.dragAndDropTargetList.indexOf(endBrick.parent) + 1
            for (i in startIndex until outPosition) {
                val brick = outsideParent.dragAndDropTargetList.removeAt(startIndex)
                brick.parent = startBrick
                enclosure.add(brick)
            }
        } else {
            val parentOfCompBrick = endBrick.parent.parent
            val positionInList = parentOfCompBrick.dragAndDropTargetList.indexOf(endBrick.parent)
            for (index in (destinationPosition until enclosure.size).withIndex()) {
                val brick = enclosure.removeAt(destinationPosition)
                brick.parent = parentOfCompBrick
                parentOfCompBrick.dragAndDropTargetList.add(positionInList + index.index + 1, brick)
            }
        }
    }

    override fun moveItemTo(position: Int, itemToMove: Brick?) {
        val brickAboveTargetPosition = getBrickAbovePosition(position)

        if (itemToMove?.isLocked == true || position > 0 && brickAboveTargetPosition.isLocked) {
            restoreItemsFromModel()
            return
        }

        if (itemToMove is ScriptBrick) {
            moveScript(itemToMove, brickAboveTargetPosition)
        } else if (itemToMove is EndBrick) {
            moveEndTo(position, itemToMove, brickAboveTargetPosition)
        } else {
            for (script in scripts) {
                script.removeBrick(itemToMove)
            }
            val destinationPosition = brickAboveTargetPosition.positionInDragAndDropTargetList + 1
            val destinationList = brickAboveTargetPosition.dragAndDropTargetList

            if (destinationPosition < destinationList.size) {
                destinationList.add(destinationPosition, itemToMove)
            } else {
                destinationList.add(itemToMove)
            }
        }
        updateItemsFromCurrentScripts()
    }

    private fun moveScript(itemToMove: ScriptBrick, brickAboveTargetPosition: Brick) {
        val scriptToMove = itemToMove.script
        val scriptAtTargetPosition = brickAboveTargetPosition.script
        val bricksInScriptToMove = scriptToMove.brickList
        val bricksInScriptAtTargetPosition = scriptAtTargetPosition.brickList

        val divideScriptAtPositionAndAddBricksToMovingScript =
            bricksInScriptToMove.isEmpty() && bricksInScriptAtTargetPosition.isNotEmpty()

        if (divideScriptAtPositionAndAddBricksToMovingScript) {
            val positionToDivideScriptAt = brickAboveTargetPosition.positionInScript + 1
            val bricksToMove: MutableList<Brick> = ArrayList()

            for (i in positionToDivideScriptAt until bricksInScriptAtTargetPosition.size) {
                bricksToMove.add(bricksInScriptAtTargetPosition[i])
            }

            bricksInScriptToMove.addAll(bricksToMove)
            bricksInScriptAtTargetPosition.removeAll(bricksToMove)
        }

        scripts.remove(scriptToMove)
        val destinationPosition = scripts.indexOf(scriptAtTargetPosition) + 1

        if (destinationPosition == scripts.size) {
            scripts.add(scriptToMove)
        } else {
            scripts.add(destinationPosition, scriptToMove)
        }
    }

    private fun getBrickAbovePosition(position: Int): Brick {
        var pos = position
        if (pos > 0) {
            pos--
        }
        while (pos >= 0 && items[pos] is GhostSuggestionBrick) {
            pos--
        }
        if (pos < 0) pos = 0
        return items[pos]
    }

    private fun isElseBrick(brick: Brick): Boolean {
        if (brick is CompositeBrick) return false
        val name = brick.javaClass.simpleName
        return name.endsWith("ElseBrick") || name.contains("Else")
    }

    private fun isEndOrElseBrick(brick: Brick): Boolean {
        if (brick is CompositeBrick) return false
        if (brick is EndBrick) return true
        val name = brick.javaClass.simpleName
        return name.endsWith("EndBrick") || name.endsWith("ElseBrick") || name.endsWith("ElseIfSeparatorBrick")
    }

    private fun getBrickDepth(brick: Brick): Int {
        var depth = 0
        var currentParent = brick.parent
        while (currentParent != null) {
            if (currentParent !is ScriptBrick) {
                if (!isElseBrick(currentParent)) {
                    depth++
                }
            }
            currentParent = currentParent.parent
        }

        if (depth > 0 && isEndOrElseBrick(brick)) {
            depth--
        }
        return depth
    }

    override fun getCount(): Int = items.size

    override fun getItemId(position: Int): Long = items[position].hashCode().toLong()

    interface SelectionListener {
        fun onSelectionChanged(selectedItemCnt: Int)
    }

    interface OnBrickClickListener {
        fun onBrickClick(item: Brick, position: Int)
        fun onBrickLongClick(item: Brick, position: Int): Boolean
    }
}
