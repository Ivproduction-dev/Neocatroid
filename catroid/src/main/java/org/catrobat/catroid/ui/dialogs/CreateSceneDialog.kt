package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.Toast
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.animation.EditorMotion

class CreateSceneDialog(
    context: Context,
    private val globalExists: Boolean,
    private val onCreateRegular: () -> Unit,
    private val onCreateGlobal: () -> Unit
) : ProjectFilesCardDialog(context) {

    init {
        val root = layoutInflater.inflate(R.layout.dialog_create_scene, null)
        setCardContent(root)
        val regular = root.findViewById<View>(R.id.create_scene_regular)
        val global = root.findViewById<View>(R.id.create_scene_global)
        if (globalExists) {
            global.alpha = 0.4f
        }
        regular.setOnClickListener { startCreating(root, onCreateRegular) }
        global.setOnClickListener {
            if (globalExists) {
                Toast.makeText(context, R.string.global_scene_already_exists, Toast.LENGTH_SHORT).show()
            } else {
                startCreating(root, onCreateGlobal)
            }
        }
    }

    private fun startCreating(root: View, create: () -> Unit) {
        if (!beginClosing()) return
        if (motion == EditorMotion.FULL) {
            val particles = root.findViewById<FrameLayout>(R.id.create_scene_particles)
            dialogCard?.let { NeoShatter.spawn(particles, it, 28) }
        }
        finishCreation(root.findViewById(R.id.create_scene_morph), create)
    }
}
