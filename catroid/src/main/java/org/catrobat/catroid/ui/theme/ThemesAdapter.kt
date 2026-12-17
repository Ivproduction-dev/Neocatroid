package org.catrobat.catroid.ui.theme

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.theme.ThemeManager.ThemeEntry

class ThemesAdapter(
    private var entries: List<ThemeEntry>,
    private var selectedId: String,
    private val onClick: (ThemeEntry) -> Unit,
    private val onLongClick: (ThemeEntry) -> Unit
) : RecyclerView.Adapter<ThemesAdapter.ThemeViewHolder>() {

    fun update(newEntries: List<ThemeEntry>, newSelectedId: String) {
        entries = newEntries
        selectedId = newSelectedId
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ThemeViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_theme_cube, parent, false)
        return ThemeViewHolder(view)
    }

    override fun onBindViewHolder(holder: ThemeViewHolder, position: Int) {
        holder.bind(entries[position], entries[position].id == selectedId)
    }

    override fun getItemCount(): Int = entries.size

    inner class ThemeViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val accent: View = itemView.findViewById(R.id.theme_accent_icon)
        private val name: TextView = itemView.findViewById(R.id.theme_name)
        private val author: TextView = itemView.findViewById(R.id.theme_author)
        private val appliedBadge: View = itemView.findViewById(R.id.theme_applied_badge)
        private val card: MaterialCardView = itemView.findViewById(R.id.theme_cube_card)

        fun bind(entry: ThemeEntry, isSelected: Boolean) {
            val palette = entry.palette
            accent.backgroundTintList = ColorStateList.valueOf(palette.accent)

            val context = itemView.context
            if (entry.isDefault) {
                name.text = context.getString(R.string.theme_default_name)
                author.visibility = View.GONE
            } else {
                name.text = palette.name ?: entry.id.substringBeforeLast('.')
                if (palette.author.isNullOrEmpty()) {
                    author.visibility = View.GONE
                } else {
                    author.visibility = View.VISIBLE
                    author.text = context.getString(R.string.theme_by_author, palette.author)
                }
            }

            appliedBadge.visibility = if (isSelected) View.VISIBLE else View.GONE
            card.strokeWidth = if (isSelected) {
                (2 * itemView.resources.displayMetrics.density).toInt()
            } else {
                0
            }
            card.strokeColor = palette.accent

            card.setOnClickListener { onClick(entry) }
            card.setOnLongClickListener {
                onLongClick(entry)
                true
            }
        }
    }
}
