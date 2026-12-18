package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.Toast
import org.catrobat.catroid.R
import kotlin.random.Random

class CreateSceneDialog(
    context: Context,
    private val globalExists: Boolean,
    private val onCreateRegular: () -> Unit,
    private val onCreateGlobal: () -> Unit
) : ProjectFilesCardDialog(context) {

    private val handler = Handler(Looper.getMainLooper())
    private var creating = false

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
        if (creating || !beginClosing()) return
        creating = true
        val card = dialogCard ?: return
        val scrim = dialogScrim
        val morph = root.findViewById<View>(R.id.create_scene_morph)
        val particles = root.findViewById<FrameLayout>(R.id.create_scene_particles)
        card.animate()
            .scaleX(1.02f)
            .scaleY(1.02f)
            .setDuration(60L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                NeoShatter.spawn(particles, card, 28)
                card.animate()
                    .alpha(0f)
                    .scaleX(0.92f)
                    .scaleY(0.92f)
                    .setDuration(140L)
                    .setInterpolator(AccelerateInterpolator())
                    .start()
                morph.alpha = 0f
                morph.visibility = View.VISIBLE
                morph.animate()
                    .alpha(1f)
                    .setDuration(220L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
            .start()
        val waitMs = Random.nextLong(700L, 3001L)
        handler.postDelayed({
            if (!isShowing) return@postDelayed
            create()
            morph.animate()
                .alpha(0f)
                .setDuration(200L)
                .setInterpolator(AccelerateInterpolator())
                .withEndAction {
                    scrim?.animate()
                        ?.alpha(0f)
                        ?.setDuration(250L)
                        ?.setInterpolator(AccelerateInterpolator())
                        ?.withEndAction { dismissImmediately() }
                        ?.start() ?: dismissImmediately()
                }
                .start()
        }, waitMs)
    }

    override fun dismiss() {
        handler.removeCallbacksAndMessages(null)
        super.dismiss()
    }
}
