package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.view.View
import org.catrobat.catroid.R

class NeoOrientationDialog(
    context: Context,
    portrait: Boolean,
    private val onPicked: (Boolean) -> Unit
) : ProjectFilesCardDialog(context) {

    init {
        val root = layoutInflater.inflate(R.layout.dialog_neo_orientation, null)
        setCardContent(root)
        root.findViewById<View>(R.id.orientation_portrait_check).visibility =
            if (portrait) View.VISIBLE else View.INVISIBLE
        root.findViewById<View>(R.id.orientation_landscape_check).visibility =
            if (portrait) View.INVISIBLE else View.VISIBLE
        root.findViewById<View>(R.id.orientation_portrait).setOnClickListener {
            dismissAnimated { onPicked(true) }
        }
        root.findViewById<View>(R.id.orientation_landscape).setOnClickListener {
            dismissAnimated { onPicked(false) }
        }
    }
}
