package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.view.View
import org.catrobat.catroid.R

class CreateSoundDialog(
    context: Context,
    private val onRecord: () -> Unit,
    private val onFile: () -> Unit
) : ProjectFilesCardDialog(context) {

    private var chosen = false

    init {
        val root = layoutInflater.inflate(R.layout.dialog_create_sound, null)
        setCardContent(root)
        root.findViewById<View>(R.id.create_sound_record).setOnClickListener { choose(onRecord) }
        root.findViewById<View>(R.id.create_sound_file).setOnClickListener { choose(onFile) }
    }

    private fun choose(action: () -> Unit) {
        if (chosen) return
        chosen = true
        dismissAnimated { action() }
    }
}
