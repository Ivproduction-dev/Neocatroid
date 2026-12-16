package org.catrobat.catroid.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import org.catrobat.catroid.R

class ProjectFilesParentAdapter(
    private val onNavigateUp: () -> Unit
) : RecyclerView.Adapter<ProjectFilesParentAdapter.ViewHolder>() {

    private var folderName: String? = null

    fun setFolder(name: String?) {
        if (folderName == name) return
        folderName = name
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = if (folderName == null) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_parent_folder, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.folderName.text = folderName.orEmpty()
        holder.itemView.setOnClickListener { onNavigateUp() }
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val folderName: TextView = view.findViewById(R.id.parent_folder_name)
    }
}
