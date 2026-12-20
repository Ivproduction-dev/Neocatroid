package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.view.View
import org.catrobat.catroid.R

class CreateLookDialog(
    context: Context,
    private val onDraw: () -> Unit,
    private val onGallery: () -> Unit
) : ProjectFilesCardDialog(context) {

    private var chosen = false

    init {
        val root = layoutInflater.inflate(R.layout.dialog_create_look, null)
        setCardContent(root)
        root.findViewById<View>(R.id.create_look_draw).setOnClickListener { choose(onDraw) }
        root.findViewById<View>(R.id.create_look_gallery).setOnClickListener { choose(onGallery) }
    }

    private fun choose(action: () -> Unit) {
        if (chosen) return
        chosen = true
        dismissAnimated { action() }
    }
}
