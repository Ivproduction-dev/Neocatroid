package org.catrobat.catroid.ui.dialogs

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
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
) : Dialog(context, R.style.NeoCatroid_Dialog_ProjectFilesActions) {

    private val binding = DialogProjectFilesActionsBinding.inflate(layoutInflater)
    private var closing = false
    private var pendingAction: (() -> Unit)? = null

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(binding.root)
        setCancelable(true)
        setCanceledOnTouchOutside(false)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        binding.actionsDialogScrim.setOnClickListener { dismissAnimated() }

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

    override fun show() {
        super.show()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val scrim = binding.actionsDialogScrim
        val card = binding.actionsDialogCard
        scrim.alpha = 0f
        card.alpha = 0f
        card.scaleX = 0.94f
        card.scaleY = 0.94f
        scrim.animate()
            .alpha(1f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        card.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        dismissAnimated()
    }

    private fun dismissAnimated(then: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        pendingAction = then
        val scrim = binding.actionsDialogScrim
        val card = binding.actionsDialogCard
        scrim.animate().cancel()
        card.animate().cancel()
        scrim.animate()
            .alpha(0f)
            .setDuration(150L)
            .setInterpolator(AccelerateInterpolator())
            .start()
        card.animate()
            .alpha(0f)
            .scaleX(0.96f)
            .scaleY(0.96f)
            .setDuration(150L)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction {
                if (isShowing) dismiss()
                val action = pendingAction
                pendingAction = null
                action?.invoke()
            }
            .start()
    }
}
