package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.widget.ImageView
import android.widget.TextView
import org.catrobat.catroid.R
import org.catrobat.catroid.databinding.DialogProjectFilesSortBinding
import org.catrobat.catroid.ui.widgets.ActionTileView

enum class ProjectFilesSortMode { NONE, NAME, SIZE, DATE }

class ProjectFilesSortDialog(
    context: Context,
    private val selected: ProjectFilesSortMode,
    private val onSelect: (ProjectFilesSortMode) -> Unit
) : ProjectFilesCardDialog(context) {

    private val binding = DialogProjectFilesSortBinding.inflate(layoutInflater)

    init {
        setCardContent(binding.root)
        bindTile(
            binding.actionSortNone,
            binding.actionSortNoneIcon,
            binding.actionSortNoneLabel,
            ProjectFilesSortMode.NONE,
            R.drawable.ic_sort_none_24,
            R.string.project_files_sort_none
        )
        bindTile(
            binding.actionSortName,
            binding.actionSortNameIcon,
            binding.actionSortNameLabel,
            ProjectFilesSortMode.NAME,
            R.drawable.ic_sort_alpha_24,
            R.string.project_files_sort_name
        )
        bindTile(
            binding.actionSortSize,
            binding.actionSortSizeIcon,
            binding.actionSortSizeLabel,
            ProjectFilesSortMode.SIZE,
            R.drawable.ic_sort_size_24,
            R.string.project_files_sort_size
        )
        bindTile(
            binding.actionSortDate,
            binding.actionSortDateIcon,
            binding.actionSortDateLabel,
            ProjectFilesSortMode.DATE,
            R.drawable.ic_sort_date_24,
            R.string.project_files_sort_date
        )
    }

    private fun bindTile(
        tile: ActionTileView,
        icon: ImageView,
        label: TextView,
        mode: ProjectFilesSortMode,
        iconRes: Int,
        labelRes: Int
    ) {
        icon.setImageResource(iconRes)
        label.setText(labelRes)
        tile.contentDescription = context.getString(labelRes)
        tile.alpha = if (mode == selected) SELECTED_ALPHA else 1f
        tile.setOnClickListener {
            if (mode == selected) {
                dismissAnimated()
            } else {
                dismissAnimated { onSelect(mode) }
            }
        }
    }

    companion object {
        private const val SELECTED_ALPHA = 0.5f
    }
}
