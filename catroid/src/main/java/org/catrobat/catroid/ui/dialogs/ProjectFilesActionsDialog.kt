package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.widget.ImageView
import android.widget.TextView
import org.catrobat.catroid.R
import org.catrobat.catroid.databinding.DialogProjectFilesActionsBinding
import org.catrobat.catroid.ui.widgets.ActionTileView

class ProjectFilesActionsDialog(
    context: Context,
    private val onAddFile: () -> Unit,
    private val onCreateFolder: () -> Unit,
    private val onOpenTerminal: () -> Unit
) : ProjectFilesCardDialog(context) {

    private val binding = DialogProjectFilesActionsBinding.inflate(layoutInflater)

    init {
        setCardContent(binding.root)
        bindTile(
            binding.actionAddFile,
            binding.actionAddFileIcon,
            binding.actionAddFileLabel,
            R.drawable.ic_action_add_file,
            R.string.project_files_action_add_file
        )
        bindTile(
            binding.actionCreateFolder,
            binding.actionCreateFolderIcon,
            binding.actionCreateFolderLabel,
            R.drawable.ic_action_create_folder,
            R.string.project_files_action_create_folder
        )
        bindTile(
            binding.actionOpenTerminal,
            binding.actionOpenTerminalIcon,
            binding.actionOpenTerminalLabel,
            R.drawable.ic_action_terminal,
            R.string.project_files_action_terminal
        )

        binding.actionAddFile.setOnClickListener { dismissAnimated(onAddFile) }
        binding.actionCreateFolder.setOnClickListener { dismissAnimated(onCreateFolder) }
        binding.actionOpenTerminal.setOnClickListener { dismissAnimated(onOpenTerminal) }
    }

    private fun bindTile(
        tile: ActionTileView,
        icon: ImageView,
        label: TextView,
        iconRes: Int,
        labelRes: Int
    ) {
        icon.setImageResource(iconRes)
        label.setText(labelRes)
        tile.contentDescription = context.getString(labelRes)
    }
}
