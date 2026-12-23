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

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.PointF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import android.view.ActionMode
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.Toast
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RelativeLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.doOnLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.danvexteam.lunoscript_annotations.LunoClass
import com.google.android.material.snackbar.Snackbar
import org.catrobat.catroid.BuildConfig
import org.catrobat.catroid.CatroidApplication
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.databinding.FragmentProjectFilesBinding
import org.catrobat.catroid.io.asynctask.saveProjectSerial
import org.catrobat.catroid.stage.StageActivity
import org.catrobat.catroid.ui.BottomBar.hideBottomBar
import org.catrobat.catroid.ui.PROJECT_DIR
import org.catrobat.catroid.ui.ProjectUploadActivity
import org.catrobat.catroid.ui.adapter.FilesAdapter
import org.catrobat.catroid.ui.adapter.FilesDragCallback
import org.catrobat.catroid.ui.adapter.ProjectFilesParentAdapter
import org.catrobat.catroid.ui.animation.DeckShuffleAnimator
import org.catrobat.catroid.ui.dialogs.ProjectFilesActionsDialog
import org.catrobat.catroid.ui.dialogs.ProjectFilesActionOverlay
import org.catrobat.catroid.ui.dialogs.ProjectFilesSortDialog
import org.catrobat.catroid.ui.dialogs.ProjectFilesSortMode
import org.catrobat.catroid.utils.SimpleTextEditorActivity
import org.catrobat.catroid.utils.Utils
import org.catrobat.catroid.utils.ProjectFileUtils
import org.catrobat.catroid.utils.ProjectFilesBackpack
import org.koin.android.ext.android.inject
import java.io.File
import java.io.FileOutputStream
import kotlin.random.Random
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@LunoClass
class ProjectFilesFragment : Fragment() {

    private val projectManager: ProjectManager by inject()
    private var _binding: FragmentProjectFilesBinding? = null
    private val binding get() = _binding!!
    private var project: Project? = null
    private var sceneName: String? = null
    private lateinit var recyclerView: RecyclerView
    private lateinit var particleLayer: FrameLayout
    private lateinit var filesAdapter: FilesAdapter
    private lateinit var parentFolderAdapter: ProjectFilesParentAdapter
    private lateinit var deckShuffle: DeckShuffleAnimator
    private var filesList = mutableListOf<String>()
    private var filesRootDir: File? = null
    private var currentDir: File? = null
    private var sortMode = ProjectFilesSortMode.NONE
    private var actionOverlay: ProjectFilesActionOverlay? = null
    private var actionMode: ActionMode? = null
    private var actionModeType = ACTION_NONE
    private var deckShuffleRunning = false
    private var transitionOverlay: View? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProjectFilesBinding.inflate(inflater, container, false)
        recyclerView = binding.recyclerViewFiles
        particleLayer = binding.particleLayer
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setHasOptionsMenu(true)
        (requireActivity() as AppCompatActivity).supportActionBar?.setTitle(R.string.project_files)

        project = projectManager.currentProject
        sceneName = projectManager.currentlyEditedScene.name
        sortMode = loadSortMode()

        setupAdd()
        setupRecyclerView()

        project?.let { proj ->
            val root = File(proj.directory, "files").absoluteFile
            if (!root.exists()) {
                root.mkdirs()
            }
            filesRootDir = root
            currentDir = root
            reloadCurrentDirectory()
        }

        hideBottomBar(requireActivity())
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.menu_project_files, menu)
        menu.findItem(R.id.project_libs)?.isVisible = false
        menu.findItem(R.id.show_details)?.isVisible = false
        menu.findItem(R.id.new_scene)?.isVisible = false
        menu.findItem(R.id.new_group)?.isVisible = false
        super.onCreateOptionsMenu(menu, inflater)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.project_files_sort -> {
                showSortDialog()
                return true
            }
            R.id.copy -> {
                startSelection(ACTION_COPY)
                return true
            }
            R.id.delete -> {
                startSelection(ACTION_DELETE)
                return true
            }
            R.id.rename -> {
                startSelection(ACTION_RENAME)
                return true
            }
            R.id.backpack -> {
                openBackpack()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private val actionModeCallback = object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            mode.menuInflater.inflate(R.menu.context_menu, menu)
            val single = actionModeType == ACTION_RENAME
            menu.findItem(R.id.overflow)?.isVisible = !single
            menu.findItem(R.id.toggle_selection)?.isVisible = !single
            filesAdapter.beginSelection(single)
            updateActionModeTitle(mode)
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
            updateActionModeTitle(mode)
            return true
        }

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            return when (item.itemId) {
                R.id.confirm -> {
                    handleSelectedAction()
                    true
                }
                R.id.toggle_selection -> {
                    filesAdapter.toggleSelectAll()
                    true
                }
                else -> false
            }
        }

        override fun onDestroyActionMode(mode: ActionMode) {
            actionMode = null
            actionModeType = ACTION_NONE
            filesAdapter.endSelection()
        }
    }

    private fun startSelection(type: Int) {
        if (!isAdded || actionMode != null) return
        if (filesList.isEmpty()) {
            Toast.makeText(requireContext(), R.string.am_empty_list, Toast.LENGTH_SHORT).show()
            return
        }
        actionModeType = type
        actionMode = requireActivity().startActionMode(actionModeCallback)
        if (actionMode == null) {
            actionModeType = ACTION_NONE
        }
    }

    private fun updateActionModeTitle(mode: ActionMode? = actionMode) {
        mode ?: return
        val count = filesAdapter.selectedCount
        mode.title = when (actionModeType) {
            ACTION_COPY -> "${getString(R.string.am_copy)} $count"
            ACTION_DELETE -> "${getString(R.string.am_delete)} $count"
            ACTION_BACKPACK -> "${getString(R.string.am_backpack)} $count"
            ACTION_RENAME -> getString(R.string.am_rename)
            else -> ""
        }
        val toggle = mode.menu.findItem(R.id.toggle_selection)
        if (actionModeType == ACTION_RENAME) {
            toggle?.isVisible = false
        } else {
            toggle?.isVisible = true
            toggle?.title = if (count == filesList.size) {
                getString(R.string.deselect_all)
            } else {
                getString(R.string.select_all)
            }
        }
    }

    private fun handleSelectedAction() {
        val selected = filesAdapter.selectedItems
        if (selected.isEmpty()) {
            finishActionMode()
            return
        }
        when (actionModeType) {
            ACTION_COPY -> {
                finishActionMode()
                copySelected(selected)
            }
            ACTION_DELETE -> {
                finishActionMode()
                showDeleteAlert(selected)
            }
            ACTION_RENAME -> {
                val name = selected.first()
                finishActionMode()
                renameFile(name)
            }
            ACTION_BACKPACK -> {
                finishActionMode()
                packSelected(selected)
            }
        }
    }

    private fun finishActionMode() {
        actionMode?.finish()
        actionMode = null
    }

    private fun setupAdd() {
        binding.projectFilesAdd.setOnClickListener {
            showActionsDialog()
        }
    }

    private fun showActionsDialog() {
        if (!isAdded) return
        ProjectFilesActionsDialog(
            context = requireContext(),
            onAddFile = { handleAdd() },
            onCreateFolder = { handleCreateFolder() },
            onOpenTerminal = { handleCmd() }
        ).show()
    }

    private fun showSortDialog() {
        if (!isAdded) return
        ProjectFilesSortDialog(requireContext(), sortMode) { mode ->
            if (mode != sortMode) {
                sortMode = mode
                filesOrderPrefs().edit().putInt(SORT_MODE_KEY, mode.ordinal).apply()
                applySortOrder()
            }
        }.show()
    }

    private fun applySortOrder() {
        val dir = currentDir ?: return
        if (deckShuffleRunning) return
        val target = orderedNames(dir, filesList)
        for (targetIndex in target.indices) {
            val currentIndex = filesList.indexOf(target[targetIndex])
            if (currentIndex < 0 || currentIndex == targetIndex) continue
            val name = filesList.removeAt(currentIndex)
            filesList.add(targetIndex, name)
            filesAdapter.notifyItemMoved(currentIndex, targetIndex)
        }
    }

    private fun reloadCurrentDirectory() {
        if (actionMode != null) {
            finishActionMode()
        }
        val dir = currentDir ?: return
        val names = dir.listFiles()?.map { it.name } ?: emptyList()
        filesList.clear()
        filesList.addAll(orderedNames(dir, names))
        filesAdapter.notifyDataSetChanged()
        updateParentFolderCard()
    }

    private fun orderedNames(dir: File, names: List<String>): List<String> =
        when (sortMode) {
            ProjectFilesSortMode.NAME -> names.sortedBy { it.lowercase() }
            ProjectFilesSortMode.SIZE -> names.sortedBy { File(dir, it).length() }
            ProjectFilesSortMode.DATE -> names.sortedByDescending { File(dir, it).lastModified() }
            ProjectFilesSortMode.NONE -> savedOrder(dir, names)
        }

    private fun savedOrder(dir: File, names: List<String>): List<String> {
        val saved = filesOrderPrefs().getString(dir.absolutePath, null) ?: return names
        if (saved.isEmpty()) return names
        val ordered = mutableListOf<String>()
        val present = names.toSet()
        for (name in saved.split('\n')) {
            if (name in present && name !in ordered) {
                ordered.add(name)
            }
        }
        for (name in names) {
            if (name !in ordered) {
                ordered.add(name)
            }
        }
        return ordered
    }

    private fun loadSortMode(): ProjectFilesSortMode =
        ProjectFilesSortMode.entries.getOrElse(
            filesOrderPrefs().getInt(SORT_MODE_KEY, ProjectFilesSortMode.NONE.ordinal)
        ) { ProjectFilesSortMode.NONE }

    private fun saveCurrentOrder() {
        val dir = currentDir ?: return
        filesOrderPrefs().edit()
            .putString(dir.absolutePath, filesList.joinToString("\n"))
            .apply()
    }

    private fun filesOrderPrefs() =
        requireContext().getSharedPreferences("project_files_order", Context.MODE_PRIVATE)

    private fun dropTargetDir(targetFolderName: String?): File? {
        val dir = currentDir ?: return null
        val root = filesRootDir ?: return null
        val target = if (targetFolderName == null) {
            dir.parentFile ?: return null
        } else {
            File(dir, targetFolderName)
        }
        val targetPath = target.absoluteFile.path
        val rootPath = root.absoluteFile.path
        if (targetPath != rootPath && !targetPath.startsWith(rootPath + File.separator)) {
            return null
        }
        return target.absoluteFile
    }

    private fun dropBlockMessage(draggedName: String, targetFolderName: String?): String? {
        val dir = currentDir ?: return getString(R.string.project_files_move_error)
        val source = File(dir, draggedName)
        if (!source.exists()) {
            return getString(R.string.project_files_not_found)
        }
        val targetDir = dropTargetDir(targetFolderName)
            ?: return getString(R.string.project_files_move_error)
        if (!targetDir.isDirectory || targetDir.absolutePath == dir.absolutePath) {
            return getString(R.string.project_files_move_error)
        }
        if (source.isDirectory) {
            val sourcePath = source.absoluteFile.path
            val targetPath = targetDir.absoluteFile.path
            if (targetPath == sourcePath ||
                targetPath.startsWith(sourcePath + File.separator)
            ) {
                return getString(R.string.project_files_move_into_itself)
            }
        }
        if (File(targetDir, draggedName).exists()) {
            return getString(R.string.project_files_move_exists)
        }
        val root = filesRootDir ?: dir
        val lockNames = mutableListOf(draggedName)
        if (targetFolderName != null) {
            lockNames.add(targetFolderName)
        }
        for (name in lockNames) {
            val file = File(dir, name)
            val lockName = try {
                file.relativeTo(root).path
            } catch (e: IllegalArgumentException) {
                name
            }
            val locker = org.catrobat.catroid.collab.ScriptLockManager.projectFileLockerOf(lockName)
            if (locker != null) {
                return getString(R.string.collab_locked_by, locker.name)
            }
        }
        return null
    }

    private fun moveIntoFolder(draggedName: String, targetFolderName: String?) {
        val dir = currentDir ?: return
        val blockMessage = dropBlockMessage(draggedName, targetFolderName)
        if (blockMessage != null) {
            saveCurrentOrder()
            Toast.makeText(requireContext(), blockMessage, Toast.LENGTH_SHORT).show()
            return
        }
        val targetDir = dropTargetDir(targetFolderName) ?: return
        val source = File(dir, draggedName)
        val moved = try {
            source.renameTo(File(targetDir, draggedName))
        } catch (e: Exception) {
            Log.e(ProjectFilesFragment::class.java.simpleName, "Move into folder failed", e)
            false
        }
        if (!moved) {
            saveCurrentOrder()
            Toast.makeText(
                requireContext(),
                R.string.project_files_move_error,
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val position = filesList.indexOf(draggedName)
        if (position >= 0) {
            filesList.removeAt(position)
            filesAdapter.notifyItemRemoved(position)
        }
        if (targetFolderName != null) {
            val folderPosition = filesList.indexOf(targetFolderName)
            if (folderPosition >= 0) {
                filesAdapter.notifyItemChanged(folderPosition)
            }
        }
        saveCurrentOrder()
        org.catrobat.catroid.collab.SyncWorker.markDirty()
    }

    private fun updateParentFolderCard() {
        val root = filesRootDir
        val dir = currentDir
        val insideFolder = root != null && dir != null &&
            dir.absolutePath != root.absolutePath
        parentFolderAdapter.setVisible(insideFolder)
    }

    private fun enterFolder(folder: File, anchorView: View? = null) {
        if (!folder.isDirectory || deckShuffleRunning) return
        if (!isAdded || _binding == null || !::deckShuffle.isInitialized || recyclerView.width == 0) {
            currentDir = folder.absoluteFile
            reloadCurrentDirectory()
            return
        }
        val anchor = anchorPoint(anchorView)
        deckShuffleRunning = true
        showTransitionOverlay()
        recyclerView.itemAnimator?.endAnimations()
        deckShuffle.animateOut(anchor) {
            if (!isAdded || _binding == null) {
                finishDeckShuffle()
                return@animateOut
            }
            currentDir = folder.absoluteFile
            reloadCurrentDirectory()
            recyclerView.post {
                if (!isAdded || _binding == null) {
                    finishDeckShuffle()
                    return@post
                }
                recyclerView.doOnLayout {
                    if (!isAdded || _binding == null) {
                        finishDeckShuffle()
                        return@doOnLayout
                    }
                    deckShuffle.animateIn(anchor) { finishDeckShuffle() }
                }
            }
        }
    }

    private fun openChildFolder(folderName: String, anchor: View) {
        val dir = currentDir ?: return
        val folder = File(dir, folderName)
        if (folder.isDirectory) {
            enterFolder(folder, anchor)
        }
    }

    private fun navigateUp(anchor: View) {
        val root = filesRootDir ?: return
        val dir = currentDir ?: return
        if (dir.absolutePath == root.absolutePath) return
        enterFolder(dir.parentFile?.absoluteFile ?: root, anchor)
    }

    private fun anchorPoint(view: View?): PointF {
        val fallback = PointF(recyclerView.width / 2f, recyclerView.height / 2f)
        if (view == null || !view.isAttachedToWindow || !recyclerView.isAttachedToWindow) return fallback
        val rvLocation = IntArray(2)
        val viewLocation = IntArray(2)
        recyclerView.getLocationInWindow(rvLocation)
        view.getLocationInWindow(viewLocation)
        return PointF(
            viewLocation[0] - rvLocation[0] + view.width / 2f,
            viewLocation[1] - rvLocation[1] + view.height / 2f
        )
    }

    private fun showTransitionOverlay() {
        if (transitionOverlay != null) return
        val overlay = View(requireContext()).apply {
            isClickable = true
            isFocusable = true
            setOnTouchListener { _, _ -> true }
        }
        binding.root.addView(
            overlay,
            RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        transitionOverlay = overlay
    }

    private fun hideTransitionOverlay() {
        val overlay = transitionOverlay ?: return
        (overlay.parent as? ViewGroup)?.removeView(overlay)
        transitionOverlay = null
    }

    private fun finishDeckShuffle() {
        deckShuffleRunning = false
        hideTransitionOverlay()
    }

    private fun handleCreateFolder() {
        val dir = currentDir ?: return
        val context = requireContext()
        val nameInput = EditText(context).apply {
            hint = context.getString(R.string.project_files_create_folder_hint)
            setSingleLine(true)
            setTextColor(ContextCompat.getColor(context, R.color.solid_white))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        }
        val density = resources.displayMetrics.density
        val container = android.widget.FrameLayout(context).apply {
            setPadding(
                (16 * density).toInt(),
                (8 * density).toInt(),
                (16 * density).toInt(),
                0
            )
            addView(nameInput)
        }

        AlertDialog.Builder(context)
            .setTitle(R.string.project_files_create_folder_title)
            .setView(container)
            .setPositiveButton(R.string.ok) { _, _ ->
                val rawName = nameInput.text.toString().trim()
                if (rawName.isEmpty()) {
                    Toast.makeText(context, R.string.project_files_create_folder_error_name, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if ("[\\\\/:*?\"<>|]".toRegex().containsMatchIn(rawName)) {
                    Toast.makeText(context, R.string.project_files_create_folder_error_chars, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val folder = File(dir, rawName)
                if (folder.exists()) {
                    Toast.makeText(context, R.string.project_files_create_folder_error_exists, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (folder.mkdirs()) {
                    org.catrobat.catroid.collab.SyncWorker.markDirty()
                    enterFolder(folder, binding.projectFilesAdd)
                } else {
                    Toast.makeText(context, R.string.project_files_create_folder_error, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel_button_text, null)
            .show()
    }

    private fun handleNewFile() {
        val proj = project ?: return
        val filesDir = File(proj.directory, "files")
        if (!filesDir.exists()) {
            filesDir.mkdirs()
        }

        val nameInput = EditText(requireContext())
        nameInput.hint = getString(R.string.project_files_new_name)
        nameInput.setTextColor(0xFF000000.toInt())
        nameInput.setHintTextColor(0xFF808080.toInt())

        val extInput = EditText(requireContext())
        extInput.hint = getString(R.string.project_files_new_ext)
        extInput.setTextColor(0xFF000000.toInt())
        extInput.setHintTextColor(0xFF808080.toInt())

        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 20, 60, 0)
            addView(nameInput)
            addView(extInput)
        }

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.project_files_new)
            .setView(container)
            .setPositiveButton(R.string.ok) { _, _ ->
                val rawName = nameInput.text.toString().trim()
                var rawExt = extInput.text.toString().trim()
                if (rawName.isEmpty()) {
                    Toast.makeText(requireContext(), R.string.project_files_new_error_name, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (rawExt.startsWith(".")) {
                    rawExt = rawExt.substring(1)
                }
                val invalid = "[\\\\/:*?\"<>|]".toRegex()
                val fileName = if (rawExt.isEmpty()) rawName else "$rawName.$rawExt"
                if (invalid.containsMatchIn(fileName)) {
                    Toast.makeText(requireContext(), R.string.project_files_new_error_chars, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val file = File(filesDir, fileName)
                if (file.exists()) {
                    Toast.makeText(requireContext(), R.string.project_files_new_error_exists, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                try {
                    if (file.createNewFile()) {
                        updateFilesList(filesDir)
                        org.catrobat.catroid.collab.SyncWorker.markDirty()
                        Toast.makeText(requireContext(), getRandomMessage(), Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(requireContext(), R.string.project_files_new_error_exists, Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    Log.e("ProjectFile", "Error creating file", e)
                    Toast.makeText(requireContext(), "Ошибка при создании: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel_button_text, null)
            .show()
    }

    private fun setupRecyclerView() {
        deckShuffle = DeckShuffleAnimator(recyclerView)
        recyclerView.itemAnimator = DefaultItemAnimator().apply {
            addDuration = 320L
            removeDuration = 220L
            moveDuration = 220L
            changeDuration = 220L
        }
        parentFolderAdapter = ProjectFilesParentAdapter { anchor -> navigateUp(anchor) }
        filesAdapter = FilesAdapter(
            project = project,
            files = filesList,
            onDelete = { fileName -> deleteFile(fileName) },
            onCopyName = { fileName -> copyName(fileName) },
            onOpen = { fileName -> openFile(fileName) },
            onRename = { fileName -> renameFile(fileName) },
            directoryProvider = { currentDir },
            onOpenFolder = { folderName, anchor -> openChildFolder(folderName, anchor) },
            onDuplicate = { fileName -> duplicateFile(fileName) }
        )
        filesAdapter.onSelectionChanged = { updateActionModeTitle() }
        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        recyclerView.adapter = ConcatAdapter(parentFolderAdapter, filesAdapter)
        val dragCallback = FilesDragCallback(
            filesAdapter = filesAdapter,
            parentItemCount = { parentFolderAdapter.itemCount },
            onOrderChanged = {
                if (sortMode != ProjectFilesSortMode.NONE) {
                    sortMode = ProjectFilesSortMode.NONE
                    filesOrderPrefs().edit().putInt(SORT_MODE_KEY, sortMode.ordinal).apply()
                }
                saveCurrentOrder()
            },
            canDropInto = { draggedName, targetFolderName ->
                dropBlockMessage(draggedName, targetFolderName) == null
            },
            onDropIntoFolder = { draggedName, targetFolderName ->
                moveIntoFolder(draggedName, targetFolderName)
            }
        )
        ItemTouchHelper(dragCallback).attachToRecyclerView(recyclerView)
    }

    private fun handleCmd() {
        project?.filesDir?.absolutePath?.let { projectPath ->

            val dialog = CommandPromptDialogFragment.newInstance(projectPath)
            dialog.show(parentFragmentManager, CommandPromptDialogFragment.TAG)
        } ?: run {
            Toast.makeText(requireContext(), "Ошибка: директория проекта не найдена", Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyToClipboard(text: String) {
        val clipboard = CatroidApplication.getAppContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Response", text)
        clipboard.setPrimaryClip(clip)
    }

    private fun openFile(fileName: String) {
        project?.let {
            val fileDirectory = currentDir ?: File(it.directory, "files")
            val file = File(fileDirectory, fileName)

            if (!file.exists()) {
                Toast.makeText(requireContext(), "Файл не найден", Toast.LENGTH_SHORT).show()
                return
            }


            val extension = file.extension.lowercase()
            val editableExtensions = listOf("txt", "py", "json", "xml", "lua", "md", "csv", "log", "rscene")

            if (extension in editableExtensions) {

                val intent = Intent(requireContext(), SimpleTextEditorActivity::class.java)
                intent.putExtra("FILE_PATH", file.absolutePath)
                startActivity(intent)
            } else {

                try {
                    val authority = "${requireContext().packageName}.fileProvider"
                    val uri = FileProvider.getUriForFile(requireContext(), authority, file)

                    val intent = Intent(Intent.ACTION_VIEW)
                    val mimeType = context?.contentResolver?.getType(uri) ?: "*/*"
                    intent.setDataAndType(uri, mimeType)
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(intent)
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(requireContext(), "Нечем открыть этот файл", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), "Ошибка открытия: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun copyName(fileName: String) {
        copyToClipboard(fileName)
        Toast.makeText(requireContext(), R.string.project_files_name_copied, Toast.LENGTH_SHORT).show()
    }

    private fun duplicateFile(fileName: String) {
        val dir = currentDir ?: return
        val source = File(dir, fileName)
        if (!source.exists()) {
            Toast.makeText(requireContext(), R.string.project_files_not_found, Toast.LENGTH_SHORT).show()
            return
        }
        copySelected(listOf(fileName))
    }

    private fun copySelected(fileNames: List<String>) {
        val dir = currentDir ?: return
        runFileAction(R.string.project_files_loading_copy, {
            var success = true
            for (name in fileNames) {
                if (!ProjectFileUtils.duplicate(File(dir, name))) {
                    success = false
                }
            }
            success
        }) { success ->
            if (success) {
                updateFilesList(dir)
                org.catrobat.catroid.collab.SyncWorker.markDirty()
                Toast.makeText(requireContext(), R.string.project_files_copied_toast, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(requireContext(), R.string.project_files_copy_error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun packSelected(fileNames: List<String>) {
        val dir = currentDir ?: return
        runFileAction(R.string.project_files_loading_pack, {
            var success = true
            for (name in fileNames) {
                if (!ProjectFilesBackpack.pack(File(dir, name))) {
                    success = false
                }
            }
            success
        }) { success ->
            if (success) {
                Toast.makeText(requireContext(), R.string.project_files_packed_toast, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(requireContext(), R.string.project_files_pack_error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openBackpack() {
        if (!isAdded) return
        val items = ProjectFilesBackpack.items()
        if (items.isEmpty()) {
            startSelection(ACTION_BACKPACK)
            return
        }
        if (filesList.isEmpty()) {
            showBackpackDialog(items)
            return
        }
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle(R.string.backpack_title)
            .setItems(arrayOf<CharSequence>(getString(R.string.pack), getString(R.string.unpack))) { _, which ->
                if (which == 0) {
                    startSelection(ACTION_BACKPACK)
                } else {
                    showBackpackDialog(items)
                }
            }
            .show()
    }

    private fun showBackpackDialog(items: List<ProjectFilesBackpack.Item>) {
        if (items.isEmpty()) {
            Toast.makeText(requireContext(), R.string.project_files_backpack_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val names = Array<CharSequence>(items.size) { items[it].name }
        val checked = BooleanArray(items.size)
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle(R.string.backpack_title)
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(R.string.unpack) { _, _ ->
                val chosen = items.filterIndexed { index, _ -> checked[index] }
                if (chosen.isNotEmpty()) {
                    unpackSelected(chosen)
                }
            }
            .setNeutralButton(R.string.delete) { _, _ ->
                val chosen = items.filterIndexed { index, _ -> checked[index] }
                deleteFromBackpack(chosen)
            }
            .setNegativeButton(R.string.cancel_button_text, null)
            .show()
    }

    private fun unpackSelected(items: List<ProjectFilesBackpack.Item>) {
        val dir = currentDir ?: return
        runFileAction(R.string.project_files_loading_unpack, {
            var success = true
            for (item in items) {
                if (!ProjectFilesBackpack.unpack(item, dir)) {
                    success = false
                }
            }
            success
        }) { success ->
            updateFilesList(dir)
            org.catrobat.catroid.collab.SyncWorker.markDirty()
            val message = if (success) {
                R.string.project_files_unpacked_toast
            } else {
                R.string.project_files_unpack_error
            }
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun deleteFromBackpack(items: List<ProjectFilesBackpack.Item>) {
        if (items.isEmpty()) return
        var deleted = 0
        for (item in items) {
            if (ProjectFilesBackpack.delete(item)) {
                deleted++
            }
        }
        val message = if (deleted > 0) {
            R.string.project_files_backpack_deleted
        } else {
            R.string.project_files_backpack_delete_error
        }
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    private fun createActionOverlay(labelRes: Int, rotating: Boolean = true): ProjectFilesActionOverlay {
        val overlay = ProjectFilesActionOverlay(requireContext(), labelRes, rotating = rotating)
        overlay.setOnDismissListener {
            if (actionOverlay === overlay) {
                actionOverlay = null
            }
        }
        actionOverlay = overlay
        overlay.show()
        return overlay
    }

    private fun runFileAction(labelRes: Int, work: () -> Boolean, onFinished: (Boolean) -> Unit) {
        if (!isAdded || _binding == null) return
        val overlay = createActionOverlay(labelRes)
        viewLifecycleOwner.lifecycleScope.launch {
            val started = SystemClock.uptimeMillis()
            val success = withContext(Dispatchers.IO) {
                try {
                    work()
                } catch (e: Exception) {
                    Log.e(ProjectFilesFragment::class.java.simpleName, "File action failed", e)
                    false
                }
            }
            val remaining = MIN_ACTION_OVERLAY_MS - (SystemClock.uptimeMillis() - started)
            if (remaining > 0) delay(remaining)
            if (actionOverlay === overlay) {
                overlay.dismiss()
            }
            if (isAdded && _binding != null) {
                onFinished(success)
            }
        }
    }

    private fun renameFile(fileName: String) {
        project?.let {
            val dir = currentDir ?: File(it.directory, "files")
            val file = File(dir, fileName)
            if (!file.exists()) {
                Toast.makeText(requireContext(), "Файл не найден", Toast.LENGTH_SHORT).show()
                return
            }

            val input = android.widget.EditText(requireContext()).apply {
                setText(fileName)
                setSelection(fileName.length)
                setSingleLine(true)
            }
            val container = android.widget.FrameLayout(requireContext()).apply {
                setPadding(
                    (16 * resources.displayMetrics.density).toInt(),
                    (8 * resources.displayMetrics.density).toInt(),
                    (16 * resources.displayMetrics.density).toInt(),
                    0
                )
                addView(input)
            }

            androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle(R.string.project_files_rename_title)
                .setView(container)
                .setPositiveButton(R.string.ok) { _, _ ->
                    val newName = input.text.toString().trim()
                    if (newName.isEmpty() || newName == fileName) {
                        return@setPositiveButton
                    }
                    if ("[\\\\/:*?\"<>|]".toRegex().containsMatchIn(newName)) {
                        Toast.makeText(requireContext(), R.string.project_files_new_error_chars, Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    val target = File(dir, newName)
                    if (target.exists()) {
                        Toast.makeText(requireContext(), R.string.project_files_new_error_exists, Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    view?.post {
                        runFileAction(R.string.project_files_loading_rename, { file.renameTo(target) }) { success ->
                            if (success) {
                                updateFilesList(dir)
                                org.catrobat.catroid.collab.SyncWorker.markDirty()
                                Toast.makeText(requireContext(), R.string.project_files_renamed, Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(requireContext(), R.string.project_files_rename_error, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
                .setNegativeButton(R.string.cancel_button_text, null)
                .show()
        }
    }

    private fun deleteFile(fileName: String) {
        showDeleteAlert(listOf(fileName))
    }

    private fun showDeleteAlert(fileNames: List<String>) {
        val dir = currentDir ?: return
        val root = filesRootDir ?: dir
        for (name in fileNames) {
            val file = File(dir, name)
            val lockName = try {
                file.relativeTo(root).path
            } catch (e: IllegalArgumentException) {
                name
            }
            val locker = org.catrobat.catroid.collab.ScriptLockManager.projectFileLockerOf(lockName)
            if (locker != null) {
                org.catrobat.catroid.utils.ToastUtil.showError(
                    requireContext(),
                    getString(R.string.collab_locked_by, locker.name)
                )
                return
            }
        }
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle(R.string.project_files_delete_title)
            .setMessage(R.string.project_files_delete_message)
            .setPositiveButton(R.string.delete) { _, _ ->
                deleteSelected(fileNames)
            }
            .setNegativeButton(R.string.cancel_button_text, null)
            .show()
    }

    private data class DeleteSnapshot(
        val name: String,
        val isDirectory: Boolean,
        val children: List<String>
    )

    private fun deleteSelected(fileNames: List<String>) {
        val dir = currentDir ?: return
        val snapshots = fileNames.map { name ->
            val file = File(dir, name)
            DeleteSnapshot(
                name = name,
                isDirectory = file.isDirectory,
                children = if (file.isDirectory) {
                    file.listFiles()?.map { it.name } ?: emptyList()
                } else {
                    emptyList()
                }
            )
        }
        if (!isAdded || _binding == null) return
        val overlay = createActionOverlay(R.string.project_files_loading_delete)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val deletion = async(Dispatchers.IO) { deleteSnapshots(dir, snapshots) }
                animateDeletion(dir, snapshots)
                val success = deletion.await()
                overlay.dismiss()
                if (isAdded && _binding != null) {
                    reloadCurrentDirectory()
                    org.catrobat.catroid.collab.SyncWorker.markDirty()
                    val message = if (success) {
                        R.string.project_files_deleted_toast
                    } else {
                        R.string.project_files_delete_error
                    }
                    Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(ProjectFilesFragment::class.java.simpleName, "Delete animation failed", e)
                overlay.dismiss()
            }
        }
    }

    private fun deleteSnapshots(dir: File, snapshots: List<DeleteSnapshot>): Boolean {
        var success = true
        for (snapshot in snapshots) {
            val file = File(dir, snapshot.name)
            val deleted = try {
                if (file.isDirectory) file.deleteRecursively() else file.delete()
            } catch (e: Exception) {
                false
            }
            if (!deleted) {
                success = false
            }
        }
        return success
    }

    private suspend fun animateDeletion(dir: File, snapshots: List<DeleteSnapshot>) {
        val originalDir = currentDir
        val originalList = filesList.toList()
        try {
            for (snapshot in snapshots) {
                if (snapshot.isDirectory) {
                    val parentList = filesList.toList()
                    val folder = File(dir, snapshot.name)
                    currentDir = folder
                    filesList.clear()
                    filesList.addAll(orderedNames(folder, snapshot.children))
                    filesAdapter.notifyDataSetChanged()
                    updateParentFolderCard()
                    recyclerView.scrollToPosition(0)
                    animateListIn()
                    for (child in filesList.toList()) {
                        val position = filesList.indexOf(child)
                        if (position >= 0) {
                            shatterItem(position)
                        }
                    }
                    animateListOut()
                    currentDir = originalDir
                    filesList.clear()
                    filesList.addAll(parentList)
                    filesAdapter.notifyDataSetChanged()
                    updateParentFolderCard()
                    recyclerView.scrollToPosition(0)
                    animateListIn()
                    delay(300L)
                }
                val position = filesList.indexOf(snapshot.name)
                if (position >= 0) {
                    shatterItem(position)
                }
            }
        } finally {
            currentDir = originalDir
            val remaining = originalList.filterNot { name -> snapshots.any { it.name == name } }
            filesList.clear()
            filesList.addAll(remaining)
            filesAdapter.notifyDataSetChanged()
            updateParentFolderCard()
            recyclerView.alpha = 1f
            recyclerView.scaleX = 1f
            recyclerView.scaleY = 1f
        }
    }

    private suspend fun animateListIn() {
        recyclerView.animate().cancel()
        recyclerView.alpha = 0f
        recyclerView.scaleX = 0.98f
        recyclerView.scaleY = 0.98f
        recyclerView.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        delay(180L)
    }

    private suspend fun animateListOut() {
        recyclerView.animate().cancel()
        recyclerView.animate()
            .alpha(0f)
            .scaleX(0.97f)
            .scaleY(0.97f)
            .setDuration(140L)
            .setInterpolator(AccelerateInterpolator())
            .start()
        delay(140L)
    }

    private suspend fun shatterItem(position: Int) {
        if (position !in filesList.indices) return
        val absolutePosition = position + parentFolderAdapter.itemCount
        val view = recyclerView.findViewHolderForAdapterPosition(absolutePosition)?.itemView
        if (view != null) {
            view.animate()
                .scaleX(1.02f)
                .scaleY(1.02f)
                .setDuration(60L)
                .setInterpolator(DecelerateInterpolator())
                .start()
            delay(60L)
            spawnParticles(view)
            view.animate()
                .alpha(0f)
                .scaleX(0.92f)
                .scaleY(0.92f)
                .setDuration(120L)
                .setInterpolator(AccelerateInterpolator())
                .start()
            delay(70L)
        }
        if (position in filesList.indices) {
            filesList.removeAt(position)
            filesAdapter.notifyItemRemoved(position)
        }
        delay(90L)
    }

    private fun spawnParticles(source: View) {
        if (!::particleLayer.isInitialized) return
        val sourceLocation = IntArray(2)
        val layerLocation = IntArray(2)
        source.getLocationOnScreen(sourceLocation)
        particleLayer.getLocationOnScreen(layerLocation)
        val left = sourceLocation[0] - layerLocation[0]
        val top = sourceLocation[1] - layerLocation[1]
        val width = source.width
        val height = source.height
        if (width <= 0 || height <= 0) return
        repeat(PARTICLE_COUNT) {
            val size = dp(4f + Random.nextFloat() * 6f)
            val particle = View(requireContext()).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(1.5f).toFloat()
                    setColor(if (Random.nextBoolean()) 0xFFB8B8BD.toInt() else 0xFF8E8E93.toInt())
                }
            }
            val params = FrameLayout.LayoutParams(size, size).apply {
                leftMargin = (left + Random.nextFloat() * width).toInt()
                topMargin = (top + Random.nextFloat() * height).toInt()
            }
            particleLayer.addView(particle, params)
            val dx = (Random.nextFloat() - 0.5f) * dp(140f)
            val dy = dp(90f + Random.nextFloat() * 180f).toFloat()
            particle.animate()
                .translationX(dx)
                .translationY(dy)
                .rotation(Random.nextFloat() * 360f)
                .alpha(0f)
                .setDuration(500L + Random.nextInt(350))
                .setInterpolator(AccelerateInterpolator())
                .withEndAction { particleLayer.removeView(particle) }
                .start()
        }
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun updateFilesList(directory: File) {
        val newFiles = directory.listFiles()?.map { it.name } ?: emptyList()
        val oldFiles = filesList.toList()

        Log.d("ProjectFile", "Number of files: ${directory.listFiles()?.size}")

        newFiles.forEach { fileName ->
            if (!oldFiles.contains(fileName)) {
                filesList.add(fileName)
                filesAdapter.notifyItemInserted(filesList.size - 1)
            }
        }

        oldFiles.forEach { fileName ->
            if (!newFiles.contains(fileName)) {
                val position = filesList.indexOf(fileName)
                if (position != -1) {
                    filesList.removeAt(position)
                    filesAdapter.notifyItemRemoved(position)
                }
            }
        }

        if (sortMode != ProjectFilesSortMode.NONE) {
            val sorted = orderedNames(directory, filesList)
            filesList.clear()
            filesList.addAll(sorted)
            filesAdapter.notifyDataSetChanged()
        }

        Log.d("ProjectFile", "Files: $filesList")
    }

    override fun onResume() {
        super.onResume()
        project?.let { proj ->
            if (projectManager.currentProject !== proj) {
                projectManager.currentProject = proj
            }
        }
        hideBottomBar(requireActivity())
        project?.let { proj ->
            val root = filesRootDir
                ?: File(proj.directory, "files").absoluteFile.also { filesRootDir = it }
            if (currentDir?.exists() != true) {
                currentDir = root
                reloadCurrentDirectory()
            } else {
                updateFilesList(currentDir ?: root)
                updateParentFolderCard()
            }
        }
        val sid = org.catrobat.catroid.collab.CollabSession.sessionId
        if (org.catrobat.catroid.collab.CollabSession.isActive && sid != null) {
            org.catrobat.catroid.collab.ScriptLockManager.start(sid)
            org.catrobat.catroid.collab.ScriptLockManager.addObserver("project_files_locks") {
                activity?.runOnUiThread { filesAdapter.notifyDataSetChanged() }
            }
            org.catrobat.catroid.collab.PresenceRenderer.addObserver("project_files_presence") {
                activity?.runOnUiThread { filesAdapter.notifyDataSetChanged() }
            }
        }
    }

    override fun onPause() {
        if (deckShuffleRunning) {
            deckShuffle.cancel()
            finishDeckShuffle()
        }
        org.catrobat.catroid.collab.ScriptLockManager.removeObserver("project_files_locks")
        org.catrobat.catroid.collab.PresenceRenderer.removeObserver("project_files_presence")
        saveProject()
        super.onPause()
    }

    override fun onDestroyView() {
        if (::deckShuffle.isInitialized) {
            deckShuffle.cancel()
        }
        deckShuffleRunning = false
        finishActionMode()
        actionOverlay?.dismissNow()
        actionOverlay = null
        if (::particleLayer.isInitialized) {
            particleLayer.removeAllViews()
        }
        hideTransitionOverlay()
        super.onDestroyView()
        _binding = null
    }

    private fun saveProject() {
        project ?: return
        saveProjectSerial(project, requireContext())
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != ADD_FILE_REQUEST) return

        val uri = if (resultCode == Activity.RESULT_OK) data?.data else null
        if (uri == null) {
            actionOverlay?.dismiss()
            return
        }
        importFileWithOverlay(uri)
    }

    private fun importFileWithOverlay(uri: Uri) {
        if (!isAdded || _binding == null) return
        val context = requireContext().applicationContext
        val overlay = actionOverlay ?: createActionOverlay(
            R.string.project_files_loading_add_file,
            rotating = false
        )
        overlay.setPhrase(R.string.project_files_loading_add_file)
        viewLifecycleOwner.lifecycleScope.launch {
            val started = SystemClock.uptimeMillis()
            delay(260L)
            val proj = project
            val filesDir = currentDir ?: proj?.let { File(it.directory, "files") }
            val imported = if (proj == null || filesDir == null) {
                null
            } else {
                withContext(Dispatchers.IO) {
                    saveFileToProject(uri, filesDir, context.contentResolver)
                }
            }
            val remaining = MIN_ACTION_OVERLAY_MS - (SystemClock.uptimeMillis() - started)
            if (remaining > 0) delay(remaining)
            if (!isAdded || _binding == null) {
                if (actionOverlay === overlay) {
                    overlay.dismissNow()
                    actionOverlay = null
                }
                return@launch
            }
            if (imported == null) {
                if (actionOverlay === overlay) overlay.dismiss()
                Toast.makeText(requireContext(), R.string.project_files_import_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (filesDir != null && currentDir?.absolutePath == filesDir.absolutePath) {
                addFileAnimated(filesDir, imported)
            } else {
                updateFilesList(currentDir ?: filesDir ?: return@launch)
            }
            if (actionOverlay === overlay) overlay.dismiss()
            org.catrobat.catroid.collab.SyncWorker.markDirty()
            Toast.makeText(requireContext(), getRandomMessage(), Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveFileToProject(
        uri: Uri,
        filesDir: File,
        resolver: ContentResolver
    ): String? {
        val fileName = File(getFileName(uri, resolver)).name.ifEmpty { "file" }
        if (!filesDir.exists()) {
            filesDir.mkdirs()
        }
        val destinationFile = File(filesDir, fileName)
        return try {
            val inputStream = resolver.openInputStream(uri) ?: return null
            FileOutputStream(destinationFile).use { outputStream ->
                inputStream.use { input ->
                    input.copyTo(outputStream)
                }
            }
            Log.d("ProjectFile", "File saved: ${destinationFile.absolutePath}")
            fileName
        } catch (e: Exception) {
            Log.e("ProjectFile", "Error saving file", e)
            destinationFile.delete()
            null
        }
    }

    private fun addFileAnimated(directory: File, fileName: String) {
        val existing = filesList.indexOf(fileName)
        if (existing >= 0) {
            filesAdapter.notifyItemChanged(existing)
            return
        }
        val sorted = orderedNames(directory, filesList + fileName)
        filesList.clear()
        filesList.addAll(sorted)
        val position = filesList.indexOf(fileName)
        if (position < 0) {
            filesAdapter.notifyDataSetChanged()
            return
        }
        filesAdapter.notifyItemInserted(position)
        recyclerView.post {
            if (!isAdded || _binding == null) return@post
            val target = parentFolderAdapter.itemCount + position
            val count = recyclerView.adapter?.itemCount ?: 0
            if (target in 0 until count) {
                recyclerView.smoothScrollToPosition(target)
            }
        }
    }

    private fun handleAdd() {
        if (!isAdded || _binding == null || actionOverlay != null) return
        createActionOverlay(R.string.project_files_loading_open_explorer, rotating = false)
        binding.root.postDelayed({
            if (!isAdded || _binding == null) {
                actionOverlay?.dismissNow()
                actionOverlay = null
                return@postDelayed
            }
            openFilePicker()
        }, 240L)
    }

    private fun openFilePicker() {
        val direct = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        try {
            val intent = if (direct) {
                openDocumentIntent()
            } else {
                Intent.createChooser(
                    getContentIntent(),
                    getString(R.string.project_files_action_add_file)
                )
            }
            startActivityForResult(intent, ADD_FILE_REQUEST)
        } catch (e: ActivityNotFoundException) {
            Log.e(ProjectFilesFragment::class.java.simpleName, "File picker not found", e)
            try {
                val fallback = if (direct) {
                    Intent.createChooser(
                        getContentIntent(),
                        getString(R.string.project_files_action_add_file)
                    )
                } else {
                    openDocumentIntent()
                }
                startActivityForResult(fallback, ADD_FILE_REQUEST)
            } catch (e2: ActivityNotFoundException) {
                Log.e(ProjectFilesFragment::class.java.simpleName, "File picker fallback not found", e2)
                actionOverlay?.dismiss()
                Toast.makeText(requireContext(), R.string.project_files_picker_error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openDocumentIntent() = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun getContentIntent() = Intent(Intent.ACTION_GET_CONTENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun handleText() {
        showToast(getRandomError())
    }

    private fun onSaveProjectComplete() {
        val currentProject = projectManager.currentProject

        if (Utils.isDefaultProject(currentProject, activity)) {
            binding.root.apply {
                Snackbar.make(binding.root, R.string.error_upload_default_project, Snackbar.LENGTH_LONG).show()
            }
            return
        }

        val intent = Intent(requireContext(), ProjectUploadActivity::class.java)
        intent.putExtra(PROJECT_DIR, currentProject.directory)

        startActivity(intent)
    }

    fun showToast(toast: String) {
        if (StageActivity.messageHandler != null) {
            val params = ArrayList<Any>(listOf(toast))
            StageActivity.messageHandler.obtainMessage(StageActivity.SHOW_TOAST, params).sendToTarget()
        } else {

            Log.e("ShowToast", "messageHandler is null!")
        }
    }

    fun getRandomMessage(): String {
        val messages = listOf(
            "Готово!",
            "Сделано!",
            "Успех!",
            "Завершено!",
            "Готово к использованию!",
            "Задача выполнена!",
            "Отличная работа!",
            "Все готово!",
            "Яйцо или курица..?",
            "Готово! Проверяй!",
            "Поехали!",
            "Вроде сделано..",
            "Проверяй, начальник э!",
            "Готово. Удачи с проектом!",
            "Работа завершена, как кофе на утро!",
            "Готово! Как будто я маг, а не программист!",
            "Все сделано! Как раз вовремя перед обедом.",
            "Все завершено! Можно идти за пирожками!",
            "Задача выполнена! Теперь можно отдохнуть и посмотреть котиков.",
            "Готово! Даже не успел заметить, как это произошло.",
            "Сделано! Осталось только отпраздновать с танцами.",
            "Готово! Минутка успокоения перед новыми приключениями.",
            "Отличная работа! Ты как супергерой, только без плаща.",
            "Готово! Наконец-то смогу отвлечься на онлайн-шопинг.",
            "Как сказать: «Сделай это» и получить: «Сделано!»? Вот так!",
            "Все готово! Теперь можем заниматься более важными делами.",
            "Задача выполнена! Как хорошая книга – не отпускает до последней страницы.",
            "Готово! Можно отдыхать, как будто мы все это сделали за пятюню.",
            "Сделано! Готовы к новым подвигам?"
        )


        val randomIndex = Random.nextInt(messages.size)

        return messages[randomIndex]
    }

    fun getRandomError(): String {
        val errorMessages = listOf(
            "Произошла ошибка! Кажется, я не тот алгоритм заказывал.",
            "Упс! Что-то пошло не так. Как будто кошка пробежала по клавиатуре.",
            "Произошла ошибка! Может, система решила немного отдохнуть?",
            "Ой! Похоже, произошла ошибка. Возможно, это программистская шутка?",
            "Произошла ошибка! Да кто придумал обновлять программу перед дедлайном?",
            "Упс! Ошибка. Наверное, мой код тоже решил поспать.",
            "Произошла ошибка! Как бы я ни старался, выводы не совпали.",
            "Ой-ой! Ошибка! Это как раз то, что нам нужно было избежать.",
            "Произошла ошибка! По всей видимости, сервер тоже устал.",
            "Упс! Ошибка. Это как забыть о важной встрече.",
            "Произошла ошибка! Может, стоит заказывать пиццу вместо кода?",
            "Ой! Ошибка. Обычно говорят, что все дороги ведут к Риму, но не сегодня.",
            "Произошла ошибка! Это не то, что я хотел об этом напомнить.",
            "Упс! Ошибка! Возможно, машина решила, что у нее выходной.",
            "Произошла ошибка! Я попытался угостить код печеньками и вот что вышло!",
            "Ой-ой! Ошибка. Наверное, в коде слишком много любопытных переменных.",
            "Произошла ошибка! Извините, не я такой - жизнь такая!",
            "Упс! Произошла ошибка. Код сам по себе иногда делает капризы.",
            "Ой! Произошла ошибка! Как будто интернет пошел на пикник без меня.",
            "Произошла ошибка! И тут, конечно, глюк всегда оказывается виноват.",
            "Упс! Ошибка. Вы знаете, прощать - это тоже искусство."
        )

        val randomIndex = Random.nextInt(errorMessages.size)

        return errorMessages[randomIndex]
    }


    private fun getFileName(uri: Uri, resolver: ContentResolver): String {
        var fileName = ""
        if (uri.scheme == "content") {
            val cursor = resolver.query(uri, null, null, null, null)
            cursor?.use {
                val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (it.moveToFirst() && nameIndex != -1) {
                    fileName = it.getString(nameIndex) ?: ""
                }
            }
        } else if (uri.scheme == "file") {
            fileName = File(uri.path ?: "").name
        }
        return fileName.ifEmpty { "file" }
    }

    companion object {
        val TAG: String = ProjectFilesFragment::class.java.simpleName

        private const val ADD_FILE_REQUEST = 15
        private const val SORT_MODE_KEY = "project_files_sort_mode"
        private const val MIN_ACTION_OVERLAY_MS = 650L
        private const val ACTION_NONE = 0
        private const val ACTION_COPY = 1
        private const val ACTION_DELETE = 2
        private const val ACTION_RENAME = 3
        private const val ACTION_BACKPACK = 4
        private const val PARTICLE_COUNT = 18
    }
}
