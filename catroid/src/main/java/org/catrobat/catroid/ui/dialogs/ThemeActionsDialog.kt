package org.catrobat.catroid.ui.dialogs

import android.content.Context
import org.catrobat.catroid.databinding.DialogThemeActionsBinding

class ThemeActionsDialog(
    context: Context,
    private val onImport: () -> Unit,
    private val onCreateTheme: () -> Unit
) : ProjectFilesCardDialog(context) {

    private val binding = DialogThemeActionsBinding.inflate(layoutInflater)

    init {
        setCardContent(binding.root)
        binding.themeActionImport.setOnClickListener { dismissAnimated(onImport) }
        binding.themeActionCreate.setOnClickListener { dismissAnimated(onCreateTheme) }
    }
}
