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
package org.catrobat.catroid.ui.fragment

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.graphics.PointF
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.ListFragment
import com.danvexteam.lunoscript_annotations.LunoClass
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.BottomBar.hideBottomBar
import org.catrobat.catroid.ui.BottomBar.showBottomBar
import org.catrobat.catroid.ui.BottomBar.showPlayButton
import org.catrobat.catroid.ui.SpriteActivity
import org.catrobat.catroid.ui.ViewSwitchLock
import org.catrobat.catroid.ui.adapter.BrickCategoryAdapter
import org.catrobat.catroid.ui.animation.DeckShuffleAnimator
import org.catrobat.catroid.ui.addTabLayout
import org.catrobat.catroid.ui.removeTabLayout
import org.catrobat.catroid.utils.SnackbarUtil
import java.util.concurrent.locks.Lock

@LunoClass
class BrickCategoryFragment : ListFragment() {
    private var previousActionBarTitle: CharSequence? = null
    private var scriptFragment: OnCategorySelectedListener? = null
    private var adapter: BrickCategoryAdapter? = null
    private val viewSwitchLock: Lock = ViewSwitchLock()
    private var deckShuffleAnimator: DeckShuffleAnimator? = null
    private var exiting = false

    companion object {
        const val BRICK_CATEGORY_FRAGMENT_TAG = "brick_category_fragment"
    }

    fun setOnCategorySelectedListener(listener: OnCategorySelectedListener) {
        scriptFragment = listener
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isRestoringPreviouslyDestroyedActivity = savedInstanceState != null
        if (isRestoringPreviouslyDestroyedActivity) {
            parentFragmentManager.popBackStack(BRICK_CATEGORY_FRAGMENT_TAG, FragmentManager.POP_BACK_STACK_INCLUSIVE)
            return
        }
        setHasOptionsMenu(true)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val rootView = inflater.inflate(R.layout.fragment_brick_categories, container, false)
        setUpActionBar()
        hideBottomBar(activity)
        setupBrickCategories()
        showGroupingV2DialogIfNeeded()
        return rootView
    }

    private fun showGroupingV2DialogIfNeeded() {
        val context = context ?: return
        if (CategoryBricksFactory.isGroupingV2Asked(context)) {
            return
        }
        androidx.appcompat.app.AlertDialog.Builder(context, R.style.Theme_NeoCatroid_Dialog)
            .setTitle(R.string.grouping_v2_dialog_title)
            .setMessage(R.string.grouping_v2_dialog_message)
            .setPositiveButton(R.string.grouping_v2_dialog_yes) { _, _ ->
                CategoryBricksFactory.setGroupingV2(context, true)
            }
            .setNegativeButton(R.string.grouping_v2_dialog_no) { _, _ ->
                CategoryBricksFactory.setGroupingV2(context, false)
            }
            .setCancelable(false)
            .show()
    }

    override fun onStart() {
        super.onStart()
        listView.onItemClickListener =
            AdapterView.OnItemClickListener setOnItemClickListener@{ parent: AdapterView<*>, view: View, position: Int, id: Long ->
                if (!viewSwitchLock.tryLock()) {
                    return@setOnItemClickListener
                }
                val category = adapter?.getItem(position)
                animateExit(view) {
                    scriptFragment?.onCategorySelected(category)
                }
            }
    }

    override fun onResume() {
        super.onResume()
        exiting = false
        hideBottomBar(activity)
        setupBrickCategories()
        SnackbarUtil.showHintSnackbar(activity, R.string.hint_category)
        animateEnter()
    }

    private fun animateEnter() {
        val list = listView ?: return
        list.post {
            if (!isAdded || list.width == 0 || list.childCount == 0) {
                return@post
            }
            if (deckShuffleAnimator == null) {
                deckShuffleAnimator = DeckShuffleAnimator(list)
            }
            for (index in 0 until list.childCount) {
                list.getChildAt(index).alpha = 1f
            }
            val anchor = PointF(list.width / 2f, list.height.toFloat())
            deckShuffleAnimator?.animateIn(anchor) {}
        }
    }

    fun animateExit(anchorView: View?, then: () -> Unit) {
        if (exiting) {
            return
        }
        val list = try {
            listView
        } catch (exception: IllegalStateException) {
            null
        }
        if (list == null || list.width == 0 || list.childCount == 0) {
            then()
            return
        }
        exiting = true
        if (deckShuffleAnimator == null) {
            deckShuffleAnimator = DeckShuffleAnimator(list)
        }
        val anchor = if (anchorView != null && anchorView.isAttachedToWindow) {
            PointF(
                anchorView.left + anchorView.width / 2f,
                anchorView.top + anchorView.height / 2f
            )
        } else {
            PointF(list.width / 2f, list.height.toFloat())
        }
        deckShuffleAnimator?.animateOut(anchor) {
            exiting = false
            if (isAdded) {
                list.visibility = View.VISIBLE
                for (index in 0 until list.childCount) {
                    list.getChildAt(index).alpha = 0f
                }
                then()
            }
        }
    }

    fun restoreAfterReturn() {
        exiting = false
        animateEnter()
    }

    override fun onDestroyView() {
        deckShuffleAnimator?.cancel()
        deckShuffleAnimator = null
        super.onDestroyView()
    }

    override fun onPause() {
        super.onPause()
        showBottomBar(activity)
        showPlayButton(activity)
    }

    override fun onDestroy() {
        super.onDestroy()
        val actionBar = (activity as? AppCompatActivity)?.supportActionBar
        val isRestoringPreviouslyDestroyedActivity = actionBar == null
        if (!isRestoringPreviouslyDestroyedActivity) {
            actionBar?.setDisplayShowTitleEnabled(true)
            actionBar?.title = previousActionBarTitle
            showBottomBar(activity)
            showPlayButton(activity)
        }
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        super.onPrepareOptionsMenu(menu)
        
        menu.findItem(R.id.delete)?.isVisible = false
        menu.findItem(R.id.copy)?.isVisible = false
        menu.findItem(R.id.backpack)?.isVisible = false
        menu.findItem(R.id.comment_in_out)?.isVisible = false
        menu.findItem(R.id.catblocks_reorder_scripts)?.isVisible = false
        menu.findItem(R.id.find)?.isVisible = false
        menu.findItem(R.id.new_group)?.isVisible = false
        menu.findItem(R.id.new_scene)?.isVisible = false
        menu.findItem(R.id.search)?.isVisible = true
    }

    private fun setUpActionBar() {
        (activity as? AppCompatActivity)?.supportActionBar?.setDisplayShowTitleEnabled(true)
        previousActionBarTitle = (activity as? AppCompatActivity)?.supportActionBar?.title.toString()
        (activity as? AppCompatActivity)?.supportActionBar?.setTitle(R.string.categories)
    }

    private fun setupBrickCategories() {
        val brickCategoryFactory = BrickCategoryListBuilder(requireActivity())
        val categories = brickCategoryFactory.getBrickCategoryViews()

        adapter = BrickCategoryAdapter(categories)
        listAdapter = adapter
    }

    override fun onAttach(context: Context) {
        super.onAttach(context)
        activity.removeTabLayout()
    }

    override fun onDetach() {
        activity.addTabLayout(SpriteActivity.FRAGMENT_SCRIPTS)
        super.onDetach()
    }

    interface OnCategorySelectedListener {
        fun onCategorySelected(category: String?)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val fragment = parentFragmentManager.findFragmentById(R.id.fragment_container)
        if (item.itemId == R.id.search && fragment is BrickCategoryFragment) {
            scriptFragment?.onCategorySelected(context?.getString(R.string.category_search_bricks))
        }
        return super.onOptionsItemSelected(item)
    }
}
