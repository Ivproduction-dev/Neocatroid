package org.catrobat.catroid.ui.dialogs

import android.content.Context
import org.catrobat.catroid.databinding.DialogThemeActionsBinding

class ThemeActionsDialog(
    context: Context,
    private val onImport: () -> Unit,
    private val onDownloadTemplate: () -> Unit
) : ProjectFilesCardDialog(context) {

    private val binding = DialogThemeActionsBinding.inflate(layoutInflater)

    init {
        setCardContent(binding.root)
        binding.themeActionImport.setOnClickListener { dismissAnimated(onImport) }
        binding.themeActionTemplate.setOnClickListener { dismissAnimated(onDownloadTemplate) }
    }
}
