package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.view.View
import org.catrobat.catroid.R

class ProjectExportDialog(
    context: Context,
    private val onItemPicked: (Int) -> Unit
) : ProjectFilesCardDialog(context) {

    init {
        val root = layoutInflater.inflate(R.layout.dialog_project_export, null)
        setCardContent(root)
        val ids = intArrayOf(
            R.id.export_item_0,
            R.id.export_item_1,
            R.id.export_item_2,
            R.id.export_item_3,
            R.id.export_item_4
        )
        ids.forEachIndexed { index, id ->
            root.findViewById<View>(id).setOnClickListener {
                dismissAnimated { onItemPicked(index) }
            }
        }
    }
}
