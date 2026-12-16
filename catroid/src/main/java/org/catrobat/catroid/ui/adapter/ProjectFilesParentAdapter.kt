package org.catrobat.catroid.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import org.catrobat.catroid.R

class ProjectFilesParentAdapter(
    private val onNavigateUp: (View) -> Unit
) : RecyclerView.Adapter<ProjectFilesParentAdapter.ViewHolder>() {

    private var visible = false

    fun setVisible(show: Boolean) {
        if (visible == show) return
        visible = show
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = if (visible) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_parent_folder, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.itemView.setOnClickListener { onNavigateUp(it) }
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view)
}
