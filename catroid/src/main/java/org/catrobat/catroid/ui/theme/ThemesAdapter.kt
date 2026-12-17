package org.catrobat.catroid.ui.theme

import android.content.res.ColorStateList
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.theme.ThemeManager.ThemeEntry

class ThemesAdapter(
    private var entries: List<ThemeEntry>,
    private var selectedId: String,
    private val onClick: (ThemeEntry) -> Unit,
    private val onDoubleClick: (ThemeEntry) -> Unit,
    private val onMenuClick: (ThemeEntry, View) -> Unit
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
        private val menuButton: ImageButton = itemView.findViewById(R.id.theme_card_menu)
        private val card: MaterialCardView = itemView.findViewById(R.id.theme_cube_card)

        private var singleTap: (() -> Unit)? = null
        private var doubleTap: (() -> Unit)? = null

        private val gestures = GestureDetector(itemView.context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                val action = singleTap ?: return false
                action()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val action = doubleTap ?: return false
                action()
                return true
            }
        })

        init {
            itemView.setOnTouchListener { _, event ->
                gestures.onTouchEvent(event)
                false
            }
        }

        fun bind(entry: ThemeEntry, isSelected: Boolean) {
            val palette = entry.palette
            accent.backgroundTintList = ColorStateList.valueOf(palette.accent)

            val context = itemView.context
            if (entry.isDefault) {
                name.text = context.getString(R.string.theme_default_name)
                author.visibility = View.GONE
                menuButton.visibility = View.GONE
            } else {
                name.text = palette.name ?: entry.id.substringBeforeLast('.')
                menuButton.visibility = View.VISIBLE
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

            singleTap = { onClick(entry) }
            doubleTap = { onDoubleClick(entry) }
            menuButton.setOnClickListener { onMenuClick(entry, it) }
        }
    }
}
