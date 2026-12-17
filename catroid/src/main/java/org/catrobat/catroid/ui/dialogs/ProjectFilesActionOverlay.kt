package org.catrobat.catroid.ui.dialogs

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import org.catrobat.catroid.R
import org.catrobat.catroid.databinding.DialogProjectFilesActionBinding

class ProjectFilesActionOverlay(
    context: Context,
    actionRes: Int
) : Dialog(context, R.style.NeoCatroid_Dialog_ProjectFilesActions) {

    private val binding = DialogProjectFilesActionBinding.inflate(layoutInflater)
    private val handler = Handler(Looper.getMainLooper())
    private val phrases = intArrayOf(
        actionRes,
        R.string.project_files_loading_more,
        R.string.project_files_loading_done
    )
    private var phraseIndex = 0
    private var closing = false

    private val rotatePhrase = object : Runnable {
        override fun run() {
            if (!isShowing || closing) return
            val phrase = binding.actionOverlayPhrase
            phrase.animate()
                .alpha(0f)
                .scaleX(0.92f)
                .scaleY(0.92f)
                .setDuration(140L)
                .setInterpolator(AccelerateInterpolator())
                .withEndAction {
                    if (!isShowing || closing) return@withEndAction
                    phraseIndex = (phraseIndex + 1) % phrases.size
                    showPhrase(phrases[phraseIndex])
                    handler.postDelayed(this, PHRASE_INTERVAL_MS)
                }
                .start()
        }
    }

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(binding.root)
        setCancelable(false)
        setCanceledOnTouchOutside(false)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }

    override fun show() {
        super.show()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        binding.root.alpha = 0f
        binding.root.animate()
            .alpha(1f)
            .setDuration(160L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        binding.actionOverlayIndicator.show()
        binding.actionOverlayContent.alpha = 0f
        binding.actionOverlayContent.scaleX = 0.9f
        binding.actionOverlayContent.scaleY = 0.9f
        binding.actionOverlayContent.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        handler.postDelayed({
            if (!isShowing || closing) return@postDelayed
            showPhrase(phrases[0])
            handler.postDelayed(rotatePhrase, PHRASE_INTERVAL_MS)
        }, PHRASE_DELAY_MS)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
    }

    override fun dismiss() {
        if (closing) return
        closing = true
        handler.removeCallbacksAndMessages(null)
        binding.root.animate()
            .alpha(0f)
            .setDuration(140L)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction {
                finishDismiss()
            }
            .start()
    }

    fun dismissNow() {
        closing = true
        handler.removeCallbacksAndMessages(null)
        finishDismiss()
    }

    private fun finishDismiss() {
        binding.actionOverlayIndicator.hide()
        if (isShowing) super.dismiss()
    }

    private fun showPhrase(res: Int) {
        binding.actionOverlayPhrase.apply {
            text = context.getString(res)
            alpha = 0f
            scaleX = 0.92f
            scaleY = 0.92f
            visibility = View.VISIBLE
            animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    companion object {
        private const val PHRASE_DELAY_MS = 200L
        private const val PHRASE_INTERVAL_MS = 1400L
    }
}
