
package org.catrobat.catroid.ui.adapter

import android.util.Log
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.danvexteam.lunoscript_annotations.LunoClass
import org.catrobat.catroid.R
import org.catrobat.catroid.content.Project
import java.io.File

@LunoClass
class FilesAdapter(
    private val project: Project?,
    private val files: MutableList<String>,
    private val onDelete: (String) -> Unit,
    private val onCopyName: (String) -> Unit,
    private val onOpen: (String) -> Unit,
    private val onRename: (String) -> Unit,
    private val directoryProvider: (() -> File?)? = null,
    private val onOpenFolder: ((String, View) -> Unit)? = null,
    private val onDuplicate: ((String) -> Unit)? = null
) : RecyclerView.Adapter<FilesAdapter.ViewHolder>() {

    private val selected = linkedSetOf<String>()
    private var singleSelection = false
    var selectionMode = false
        private set
    var onSelectionChanged: ((Int) -> Unit)? = null

    val selectedItems: List<String> get() = selected.toList()
    val selectedCount: Int get() = selected.size

    fun beginSelection(single: Boolean = false) {
        selectionMode = true
        singleSelection = single
        selected.clear()
        notifyDataSetChanged()
        onSelectionChanged?.invoke(0)
    }

    fun endSelection() {
        selectionMode = false
        singleSelection = false
        selected.clear()
        notifyDataSetChanged()
        onSelectionChanged?.invoke(0)
    }

    fun toggleSelection(fileName: String) {
        if (!selectionMode) return
        if (singleSelection) {
            selected.clear()
            selected.add(fileName)
        } else if (!selected.add(fileName)) {
            selected.remove(fileName)
        }
        val position = files.indexOf(fileName)
        if (position >= 0) notifyItemChanged(position)
        onSelectionChanged?.invoke(selected.size)
    }

    fun toggleSelectAll() {
        if (!selectionMode || singleSelection) return
        if (selected.size == files.size) {
            selected.clear()
        } else {
            selected.clear()
            selected.addAll(files)
        }
        notifyDataSetChanged()
        onSelectionChanged?.invoke(selected.size)
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val fileName: TextView = view.findViewById(R.id.file_name)
        val fileSize: TextView = view.findViewById(R.id.file_size)
        val fileIcon: ImageView = view.findViewById(R.id.file_icon)
        val fileMenuButton: ImageButton = view.findViewById(R.id.file_menu_button)
        val fileCheckbox: CheckBox = view.findViewById(R.id.file_checkbox)

        var onSingleTap: (() -> Unit)? = null
        var onDoubleTap: (() -> Unit)? = null

        private val gestures = GestureDetector(view.context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                val action = onSingleTap ?: return false
                action()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val action = onDoubleTap ?: return false
                action()
                return true
            }
        })

        init {
            view.setOnTouchListener { _, event ->
                gestures.onTouchEvent(event)
                false
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {

        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_file, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val fileName = files[position]
        holder.fileName.text = fileName

        val dir = directoryProvider?.invoke()
        val file = if (dir != null) {
            File(dir, fileName)
        } else {
            project?.getFile(fileName) ?: project?.getLib(fileName)
        }
        val lockName = resolveLockName(file, dir, fileName)

        if (file?.isDirectory == true) {
            holder.fileIcon.setImageResource(R.drawable.folder_copy_24px)
            val itemsCount = file.listFiles()?.size ?: 0
            holder.fileSize.text = holder.itemView.context.getString(R.string.project_files_elements_count, itemsCount)
        } else {
            val extension = fileName.substringAfterLast('.', "").lowercase()
            val iconRes = when (extension) {
                "py", "lua", "js", "java", "kt", "xml", "json", "txt", "md" -> R.drawable.code_24px
                "png", "jpg", "jpeg", "webp" -> R.drawable.ic_draw_image
                "mp3", "wav", "ogg" -> R.drawable.ic_music_library
                "rscene", "glb", "obj" -> R.drawable.deployed_code_24px
                else -> R.drawable.file_present_24px
            }
            holder.fileIcon.setImageResource(iconRes)
            holder.fileSize.text = if (file?.exists() == true) {
                formatFileSize(file.length())
            } else {
                "Файл не найден"
            }
        }

        val density = holder.itemView.context.resources.displayMetrics.density
        holder.itemView.scaleX = 1f
        holder.itemView.scaleY = 1f
        val locker = org.catrobat.catroid.collab.ScriptLockManager.projectFileLockerOf(lockName)

        if (locker != null) {
            holder.itemView.alpha = 0.72f
            val color = org.catrobat.catroid.collab.PresenceColors.colorInt(locker.colorHue)
            holder.itemView.foreground = org.catrobat.catroid.collab.PresenceBorderDrawable(listOf(color), density)
        } else if (org.catrobat.catroid.collab.ScriptLockManager.isProjectFileHeldByMe(lockName)) {
            holder.itemView.alpha = 1.0f
            val myColor = org.catrobat.catroid.collab.PresenceColors.colorInt(org.catrobat.catroid.collab.PresenceRenderer.myHue)
            holder.itemView.foreground = org.catrobat.catroid.collab.PresenceBorderDrawable(listOf(myColor), density)
        } else {
            holder.itemView.alpha = 1.0f
            if (holder.itemView.foreground is org.catrobat.catroid.collab.PresenceBorderDrawable) {
                holder.itemView.foreground = null
            }
        }

        holder.fileMenuButton.setOnClickListener { anchor ->
            val popup = androidx.appcompat.widget.PopupMenu(anchor.context, anchor)
            popup.menu.add(0, 1, 0, anchor.context.getString(R.string.delete))
            popup.menu.add(0, 2, 1, anchor.context.getString(R.string.project_files_menu_rename))
            popup.menu.add(
                0,
                3,
                2,
                anchor.context.getString(
                    if (onDuplicate != null) R.string.project_files_menu_copy else R.string.project_files_menu_copy_name
                )
            )
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> {
                        val fileLocker = org.catrobat.catroid.collab.ScriptLockManager.projectFileLockerOf(lockName)
                        if (fileLocker != null) {
                            val context = anchor.context
                            org.catrobat.catroid.utils.ToastUtil.showError(
                                context,
                                context.getString(R.string.collab_locked_by, fileLocker.name)
                            )
                        } else {
                            onDelete(fileName)
                        }
                    }
                    2 -> onRename(fileName)
                    3 -> (onDuplicate ?: onCopyName)(fileName)
                }
                true
            }
            popup.show()
        }

        holder.fileCheckbox.visibility = if (selectionMode) View.VISIBLE else View.GONE
        holder.fileMenuButton.visibility = if (selectionMode) View.INVISIBLE else View.VISIBLE
        holder.fileCheckbox.isChecked = fileName in selected

        holder.onSingleTap = {
            if (selectionMode) {
                toggleSelection(fileName)
            } else if (file?.isDirectory == true && onOpenFolder != null) {
                onOpenFolder.invoke(fileName, holder.itemView)
            } else {
                onOpen(fileName)
            }
        }
        if (selectionMode) {
            holder.onDoubleTap = null
        } else {
            holder.onDoubleTap = { onCopyName(fileName) }
        }
    }

    fun fileNameAt(position: Int): String? = files.getOrNull(position)

    fun isFolderAt(position: Int): Boolean {
        val fileName = files.getOrNull(position) ?: return false
        val dir = directoryProvider?.invoke() ?: return false
        return File(dir, fileName).isDirectory
    }

    fun moveItem(fromPosition: Int, toPosition: Int): Boolean {
        if (selectionMode) return false
        if (fromPosition !in files.indices || toPosition !in files.indices) return false
        if (fromPosition == toPosition) return false
        val item = files.removeAt(fromPosition)
        files.add(toPosition, item)
        notifyItemMoved(fromPosition, toPosition)
        return true
    }

    private fun resolveLockName(file: File?, dir: File?, fallback: String): String {
        if (dir == null || file == null) return fallback
        val filesDir = project?.getFilesDir() ?: return fallback
        return try {
            file.relativeTo(filesDir).path
        } catch (e: IllegalArgumentException) {
            fallback
        }
    }

    fun formatFileSize(size: Long): String {
        val units = arrayOf("Б", "КБ", "МБ", "ГБ", "ТБ")
        var sizeInUnits = size.toDouble()
        var index = 0

        while (sizeInUnits >= 1024 && index < units.size - 1) {
            sizeInUnits /= 1024
            index++
        }

        return String.format("%.1f %s", sizeInUnits, units[index])
    }


    override fun getItemCount() = files.size
}
