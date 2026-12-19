package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.view.View
import android.widget.Toast
import org.catrobat.catroid.R

class CreateObjectDialog(
    context: Context,
    private val backpackEmpty: Boolean,
    private val onDraw: () -> Unit,
    private val onGallery: () -> Unit,
    private val onEmpty: () -> Unit,
    private val onBackpack: () -> Unit
) : ProjectFilesCardDialog(context) {

    private var chosen = false

    init {
        val root = layoutInflater.inflate(R.layout.dialog_create_object, null)
        setCardContent(root)
        val backpack = root.findViewById<View>(R.id.create_object_backpack)
        if (backpackEmpty) {
            backpack.alpha = 0.4f
        }
        root.findViewById<View>(R.id.create_object_draw).setOnClickListener { choose(onDraw) }
        root.findViewById<View>(R.id.create_object_gallery).setOnClickListener { choose(onGallery) }
        root.findViewById<View>(R.id.create_object_empty).setOnClickListener { choose(onEmpty) }
        backpack.setOnClickListener {
            if (backpackEmpty) {
                Toast.makeText(context, R.string.backpack_empty, Toast.LENGTH_SHORT).show()
            } else {
                choose(onBackpack)
            }
        }
    }

    private fun choose(action: () -> Unit) {
        if (chosen) return
        chosen = true
        dismissAnimated { action() }
    }
}
