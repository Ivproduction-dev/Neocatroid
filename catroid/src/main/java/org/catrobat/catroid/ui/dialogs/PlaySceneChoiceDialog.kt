package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.view.View
import android.widget.TextView
import org.catrobat.catroid.R

class PlaySceneChoiceDialog(
    context: Context,
    defaultSceneName: String,
    currentSceneName: String,
    onFirst: () -> Unit,
    onCurrent: () -> Unit
) : ProjectFilesCardDialog(context) {

    init {
        val root = layoutInflater.inflate(R.layout.dialog_play_scene, null)
        setCardContent(root)
        root.findViewById<TextView>(R.id.play_scene_first_label).text =
            String.format(context.getString(R.string.play_scene_dialog_default), defaultSceneName)
        root.findViewById<TextView>(R.id.play_scene_current_label).text =
            String.format(context.getString(R.string.play_scene_dialog_current), currentSceneName)
        root.findViewById<View>(R.id.play_scene_first).setOnClickListener {
            dismissAnimated(onFirst)
        }
        root.findViewById<View>(R.id.play_scene_current).setOnClickListener {
            dismissAnimated(onCurrent)
        }
    }
}
