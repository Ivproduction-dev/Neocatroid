package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.graphics.PointF
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.doOnLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.animation.DeckShuffleAnimator
import java.io.File

class FormulaFilePickerDialog(
    context: Context,
    private val filesRoot: File,
    private val onFilePicked: (String) -> Unit
) : ProjectFilesCardDialog(context) {

    private data class Entry(val file: File, val isParent: Boolean = false)

    private var currentDir: File = filesRoot.absoluteFile
    private var entries: List<Entry> = emptyList()
    private var shuffleRunning = false

    private lateinit var recyclerView: RecyclerView
    private lateinit var pathView: TextView
    private lateinit var emptyView: TextView
    private lateinit var deckShuffle: DeckShuffleAnimator
    private lateinit var adapter: Adapter

    init {
        val root = layoutInflater.inflate(R.layout.dialog_formula_file_picker, null)
        setCardContent(root)
        recyclerView = root.findViewById(R.id.file_picker_list)
        pathView = root.findViewById(R.id.file_picker_path)
        emptyView = root.findViewById(R.id.file_picker_empty)
        deckShuffle = DeckShuffleAnimator(recyclerView)
        adapter = Adapter()
        recyclerView.layoutManager = LinearLayoutManager(context)
        recyclerView.adapter = adapter
        root.findViewById<View>(R.id.file_picker_cancel).setOnClickListener {
            dismissAnimated()
        }
        onOutsideTap = {
            if (currentDir.absolutePath != filesRoot.absolutePath) {
                enterFolder(currentDir.parentFile?.absoluteFile ?: filesRoot, null)
            } else {
                dismissAnimated()
            }
        }
        reload()
    }

    private fun reload() {
        val children = currentDir.listFiles()?.toList().orEmpty()
        val folders = children.filter { it.isDirectory }
            .sortedBy { it.name.lowercase() }
        val files = children.filter { it.isFile }
            .sortedBy { it.name.lowercase() }
        val result = mutableListOf<Entry>()
        if (currentDir.absolutePath != filesRoot.absolutePath) {
            result.add(Entry(currentDir.parentFile?.absoluteFile ?: filesRoot, isParent = true))
        }
        result.addAll(folders.map { Entry(it) })
        result.addAll(files.map { Entry(it) })
        entries = result
        adapter.notifyDataSetChanged()
        emptyView.visibility = if (folders.isEmpty() && files.isEmpty()) View.VISIBLE else View.GONE
        pathView.text = relativePath(currentDir).ifEmpty { "files" }
            .let { if (it == "files") it else "files/$it" }
    }

    private fun relativePath(file: File): String {
        val rootPath = filesRoot.absolutePath
        val path = file.absolutePath
        if (path == rootPath) return ""
        return path.removePrefix("$rootPath/").replace(File.separatorChar, '/')
    }

    private fun enterFolder(folder: File, anchorView: View?) {
        if (!folder.isDirectory || shuffleRunning) return
        if (recyclerView.width == 0) {
            currentDir = folder.absoluteFile
            reload()
            return
        }
        val anchor = anchorPoint(anchorView)
        shuffleRunning = true
        recyclerView.itemAnimator?.endAnimations()
        deckShuffle.animateOut(anchor) {
            currentDir = folder.absoluteFile
            reload()
            recyclerView.post {
                recyclerView.doOnLayout {
                    deckShuffle.animateIn(anchor) { shuffleRunning = false }
                }
            }
        }
    }

    private fun anchorPoint(view: View?): PointF {
        val fallback = PointF(recyclerView.width / 2f, recyclerView.height / 2f)
        if (view == null || !view.isAttachedToWindow || !recyclerView.isAttachedToWindow) {
            return fallback
        }
        val rvLocation = IntArray(2)
        val viewLocation = IntArray(2)
        recyclerView.getLocationInWindow(rvLocation)
        view.getLocationInWindow(viewLocation)
        return PointF(
            viewLocation[0] - rvLocation[0] + view.width / 2f,
            viewLocation[1] - rvLocation[1] + view.height / 2f
        )
    }

    private inner class Adapter : RecyclerView.Adapter<Adapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.file_picker_icon)
            val name: TextView = view.findViewById(R.id.file_picker_name)
            val size: TextView = view.findViewById(R.id.file_picker_size)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_formula_file_picker, parent, false)
            return ViewHolder(view)
        }

        override fun getItemCount(): Int = entries.size

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val entry = entries[position]
            val file = entry.file
            when {
                entry.isParent -> {
                    holder.icon.setImageResource(R.drawable.folder_copy_24px)
                    holder.name.text = ".."
                    holder.size.setText(R.string.project_files_parent_folder)
                }
                file.isDirectory -> {
                    holder.icon.setImageResource(R.drawable.folder_copy_24px)
                    holder.name.text = file.name + "/"
                    holder.size.text = holder.itemView.context.getString(
                        R.string.project_files_elements_count,
                        file.listFiles()?.size ?: 0
                    )
                }
                else -> {
                    val extension = file.name.substringAfterLast('.', "").lowercase()
                    holder.icon.setImageResource(
                        when (extension) {
                            "py", "lua", "js", "java", "kt", "xml", "json", "txt", "md" ->
                                R.drawable.code_24px
                            "png", "jpg", "jpeg", "webp" -> R.drawable.ic_draw_image
                            "mp3", "wav", "ogg" -> R.drawable.ic_music_library
                            "rscene", "glb", "obj" -> R.drawable.deployed_code_24px
                            else -> R.drawable.file_present_24px
                        }
                    )
                    holder.name.text = file.name
                    holder.size.text = formatFileSize(file.length())
                }
            }
            holder.itemView.setOnClickListener { view ->
                if (shuffleRunning) return@setOnClickListener
                if (entry.isParent || file.isDirectory) {
                    enterFolder(file, view)
                } else {
                    val path = relativePath(file)
                    dismissAnimated { onFilePicked(path) }
                }
            }
        }

        private fun formatFileSize(size: Long): String {
            val units = arrayOf("Б", "КБ", "МБ", "ГБ", "ТБ")
            var sizeInUnits = size.toDouble()
            var index = 0
            while (sizeInUnits >= 1024 && index < units.size - 1) {
                sizeInUnits /= 1024
                index++
            }
            return String.format("%.1f %s", sizeInUnits, units[index])
        }
    }
}
