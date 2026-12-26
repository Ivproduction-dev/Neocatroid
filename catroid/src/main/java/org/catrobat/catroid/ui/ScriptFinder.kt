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
package org.catrobat.catroid.ui

import android.content.Context
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.util.Log
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.common.Nameable
import org.catrobat.catroid.content.bricks.Brick
import org.catrobat.catroid.databinding.ViewScriptFinderBinding
import org.catrobat.catroid.utils.ToastUtil
import org.koin.java.KoinJavaComponent.inject
import java.util.ArrayList
import java.util.Locale

class ScriptFinder(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {

    private var onResultFoundListener: OnResultFoundListener? = null
    private var onCloseListener: OnCloseListener? = null
    private var onOpenListener: OnOpenListener? = null
    private val projectManager: ProjectManager by inject(ProjectManager::class.java)

    private var searchResults: MutableList<Array<Int>>? = null
    private var searchResultIndex = 0
    private var searchQuery = ""
    private var pendingSearch: Runnable? = null

    private var binding: ViewScriptFinderBinding

    private fun showNavigationButtons() {
        binding.findNext.visibility = VISIBLE
        binding.findPrevious.visibility = VISIBLE
        binding.searchPositionIndicator.visibility = VISIBLE
        binding.find.visibility = GONE
    }

    private fun hideNavigationButtons() {
        binding.findNext.visibility = GONE
        binding.findPrevious.visibility = GONE
        binding.searchPositionIndicator.visibility = GONE
        binding.find.visibility = VISIBLE
    }

    private fun formatSearchQuery(query: CharSequence): String = query.toString().trim()
        .toLowerCase(Locale.ROOT)

    init {
        orientation = VERTICAL
        val inflater = context.getSystemService(Context.LAYOUT_INFLATER_SERVICE) as LayoutInflater
        binding = ViewScriptFinderBinding.inflate(inflater, this)

        binding.find.setOnClickListener { find() }
        binding.findNext.setOnClickListener { findNext() }
        binding.findPrevious.setOnClickListener { findPrevious() }
        binding.close.setOnClickListener { close() }

        val textWatcher: TextWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) =
                Unit

            override fun onTextChanged(newText: CharSequence, start: Int, before: Int, count: Int) {
                if (pendingSearch != null && searchQuery != formatSearchQuery(newText)) cancelSearch()
                if (searchQuery.isNotEmpty() && searchQuery == formatSearchQuery(newText) && pendingSearch == null) {
                    showNavigationButtons()
                } else {
                    hideNavigationButtons()
                }
            }

            override fun afterTextChanged(s: Editable) = Unit
        }
        binding.searchBar.addTextChangedListener(textWatcher)
        binding.searchBar.setOnEditorActionListener { _, actionId, keyEvent ->
            when (actionId) {
                EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_DONE -> find()
                else -> if (keyEvent?.keyCode == KeyEvent.KEYCODE_ENTER && keyEvent.action == KeyEvent.ACTION_DOWN) find()
            }
            false
        }
    }

    companion object {
        val TAG = ScriptFinder::class.java.simpleName

        @Suppress("ComplexMethod", "TooGenericExceptionCaught")
        fun searchBrickViews(v: View?, searchQuery: String): Boolean {
            try {
                if (v is Spinner) {
                    val selectedItem = v.selectedItem
                    if (selectedItem is Nameable && selectedItem.name.toLowerCase(Locale.ROOT)
                            .contains(searchQuery)
                    ) {
                        return true
                    }
                } else if (v is ViewGroup) {
                    for (i in 0 until v.childCount) {
                        val child = v.getChildAt(i)
                        val queryFoundInBrick = searchBrickViews(child, searchQuery)
                        if (queryFoundInBrick) {
                            return true
                        }
                    }
                } else if (v is TextView && v.text.toString().toLowerCase(Locale.ROOT)
                        .contains(searchQuery)
                ) {
                    return true
                }
            } catch (e: NullPointerException) {
                Log.e(TAG, Log.getStackTraceString(e))
            }
            return false
        }
    }

    private fun find() {
        val query = formatSearchQuery(binding.searchBar.text)
        if (pendingSearch != null && searchQuery == query) return
        if (query.isNotEmpty()) {
            if (searchQuery != query) {
                fillIndices(query)
            } else if (searchResults != null) {
                findNext()
            }
        } else {
            ToastUtil.showError(
                context,
                context.getString(R.string.query_field_is_empty)
            )
        }
    }

    private fun findNext() {
        searchResults?.let {
            if (it.isNotEmpty()) {
                searchResultIndex = (searchResultIndex + 1) % it.size
                updateUI()
            } else {
                binding.searchPositionIndicator.text = "0/0"
                ToastUtil.showError(context, context.getString(R.string.no_results_found))
            }
        }
    }

    private fun findPrevious() {
        searchResults?.let {
            if (it.isNotEmpty()) {
                searchResultIndex =
                    if (searchResultIndex == 0) it.size - 1 else searchResultIndex - 1
                updateUI()
            } else {
                binding.searchPositionIndicator.text = "0/0"
                ToastUtil.showError(context, context.getString(R.string.no_results_found))
            }
        }
    }

    private fun updateUI() {
        val result = searchResults?.get(searchResultIndex)
        binding.searchPositionIndicator.text = String.format(
            Locale.ROOT, "%d/%d", searchResultIndex + 1,
            searchResults?.size
        )

        result?.let {
            searchResults?.size?.let { it1 ->
                onResultFoundListener?.onResultFound(
                    it[0], it[1], it[2], it1,
                    binding.sceneAndSpriteName
                )
            }
        }
    }

    fun cancelPendingSearch() {
        if (pendingSearch != null) cancelSearch()
    }

    private fun cancelSearch() {
        pendingSearch?.let { removeCallbacks(it) }
        pendingSearch = null
        searchQuery = ""
        binding.progressBar.visibility = GONE
        hideNavigationButtons()
    }

    fun fillIndices(query: String) {
        cancelSearch()
        val project = projectManager.currentProject ?: return
        val results = ArrayList<Array<Int>>()
        searchResultIndex = -1
        searchQuery = query
        searchResults = null
        binding.find.visibility = GONE
        binding.progressBar.visibility = VISIBLE

        // Inflate views on the UI thread, yielding between scripts and individual bricks.
        val search = object : Runnable {
            var sceneIndex = 0
            var spriteIndex = 0
            var scriptIndex = 0
            var scriptOffset = 0
            var brickIndex = 0
            val bricks = ArrayList<Brick>()

            override fun run() {
                if (pendingSearch !== this) return
                if (!isOpen || !isAttachedToWindow || project !== projectManager.currentProject) return cancelSearch()
                val deadline = SystemClock.uptimeMillis() + 6L
                try {
                    while (sceneIndex < project.sceneList.size) {
                        val scene = project.sceneList[sceneIndex]
                        val sprite = scene.spriteList.getOrNull(spriteIndex)
                        if (sprite == null) {
                            sceneIndex++
                            spriteIndex = 0
                            continue
                        }
                        projectManager.withBrickPreview(project, scene, sprite) {
                            while (scriptIndex < sprite.scriptList.size) {
                                if (bricks.isEmpty()) {
                                    val script = sprite.scriptList[scriptIndex]
                                    script.setParents()
                                    script.addToFlatList(bricks)
                                }
                                while (brickIndex < bricks.size) {
                                    val brick = bricks[brickIndex]
                                    if (searchBrickViews(brick.getView(context), query)) {
                                        results.add(arrayOf(sceneIndex, spriteIndex, scriptOffset + brickIndex))
                                    }
                                    brickIndex++
                                    if (SystemClock.uptimeMillis() >= deadline) return@withBrickPreview
                                }
                                scriptOffset += bricks.size
                                bricks.clear()
                                brickIndex = 0
                                scriptIndex++
                                if (SystemClock.uptimeMillis() >= deadline) break
                            }
                        }
                        if (scriptIndex >= sprite.scriptList.size) {
                            bricks.clear()
                            brickIndex = 0
                            scriptOffset = 0
                            scriptIndex = 0
                            spriteIndex++
                        }
                        if (SystemClock.uptimeMillis() >= deadline) {
                            postOnAnimation(this)
                            return
                        }
                    }
                } catch (e: Exception) {
                    cancelSearch()
                    Log.e(TAG, "Could not search script views", e)
                    ToastUtil.showError(context, R.string.search_failed)
                    return
                }
                pendingSearch = null
                binding.progressBar.visibility = GONE
                searchResults = results
                showNavigationButtons()
                findNext()
            }
        }
        pendingSearch = search
        postOnAnimation(search)
    }

    override fun onDetachedFromWindow() {
        cancelPendingSearch()
        super.onDetachedFromWindow()
    }

    val isOpen: Boolean
        get() = visibility == VISIBLE

    fun open() {
        this.visibility = VISIBLE
        val inputMethodManager =
            context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        inputMethodManager.toggleSoftInputFromWindow(
            binding.searchBar.applicationWindowToken,
            InputMethodManager.SHOW_FORCED, 0
        )
        onOpenListener?.onOpen()
        binding.searchBar.requestFocus()
    }

    fun close() {
        cancelSearch()
        this.visibility = GONE
        searchResults?.clear()

        binding.searchBar.setText("")
        searchQuery = ""
        onCloseListener?.onClose()
        this.hideKeyboard()
    }

    val isClosed: Boolean
        get() = visibility == GONE

    fun setOnResultFoundListener(onResultFoundListener: OnResultFoundListener?) {
        this.onResultFoundListener = onResultFoundListener
    }

    fun setOnCloseListener(onCloseListener: OnCloseListener?) {
        this.onCloseListener = onCloseListener
    }

    fun setOnOpenListener(onOpenListener: OnOpenListener?) {
        this.onOpenListener = onOpenListener
    }

    interface OnResultFoundListener {
        fun onResultFound(
            sceneIndex: Int,
            spriteIndex: Int,
            brickIndex: Int,
            totalResults: Int,
            textView: TextView?
        )
    }

    interface OnCloseListener {
        fun onClose()
    }

    interface OnOpenListener {
        fun onOpen()
    }
}
