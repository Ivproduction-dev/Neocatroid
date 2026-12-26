package org.catrobat.catroid.ui.dialogs

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.ColorUtils
import org.catrobat.catroid.R
import org.catrobat.catroid.databinding.DialogProjectFilesActionBinding
import org.catrobat.catroid.ui.animation.EditorMotion

class ProjectFilesActionOverlay(
    context: Context,
    actionRes: Int,
    private val targetBackgroundColor: Int? = null,
    private val rotating: Boolean = true
) : Dialog(context, R.style.NeoCatroid_Dialog_ProjectFilesActions) {

    private val binding = DialogProjectFilesActionBinding.inflate(layoutInflater)
    private val motion = EditorMotion.from(context)
    private val handler = Handler(Looper.getMainLooper())
    private val phrases = intArrayOf(
        actionRes,
        R.string.project_files_loading_more
    )
    private var phraseIndex = 0
    private var closing = false
    private var colorAnimator: ValueAnimator? = null

    private val rotatePhrase = object : Runnable {
        override fun run() {
            if (!isShowing || closing) return
            val phrase = binding.actionOverlayPhrase
            phrase.animate()
                .alpha(0f)
                .scaleX(0.92f)
                .scaleY(0.92f)
                .setDuration(motion.duration(140))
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
            .setDuration(motion.duration(160))
            .setInterpolator(DecelerateInterpolator())
            .start()
        binding.actionOverlayContent.alpha = 0f
        binding.actionOverlayContent.scaleX = 0.9f
        binding.actionOverlayContent.scaleY = 0.9f
        binding.actionOverlayContent.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(motion.duration(220))
            .setInterpolator(DecelerateInterpolator())
            .start()
        if (targetBackgroundColor != null) {
            val lightBackground = ColorUtils.blendARGB(targetBackgroundColor, Color.WHITE, 0.12f)
            val overlayColor = ColorUtils.setAlphaComponent(lightBackground, 245)
            val lightContent = ColorUtils.calculateLuminance(overlayColor) > 0.5
            val contentColor = if (lightContent) Color.BLACK else Color.WHITE
            val circleColor = if (lightContent) 0xFFD8D8DD.toInt() else 0xFF48484A.toInt()
            binding.actionOverlayCircle.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(circleColor)
            }
            colorAnimator = ValueAnimator.ofObject(
                ArgbEvaluator(),
                Color.argb(102, 0, 0, 0),
                overlayColor
            ).apply {
                duration = minOf(motion.duration(650), motion.feedbackMs)
                interpolator = DecelerateInterpolator()
                addUpdateListener { animator ->
                    binding.actionOverlayDim.setBackgroundColor(animator.animatedValue as Int)
                    val animatedContent = ArgbEvaluator().evaluate(
                        animator.animatedFraction,
                        Color.WHITE,
                        contentColor
                    ) as Int
                    binding.actionOverlayPhrase.setTextColor(animatedContent)
                    binding.actionOverlayIndicator.setIndicatorColor(animatedContent)
                }
                start()
            }
        }
        showPhrase(phrases[0])
        if (rotating && motion != EditorMotion.OFF) {
            handler.postDelayed(rotatePhrase, PHRASE_INTERVAL_MS)
        }
    }

    fun setPhrase(res: Int) {
        if (closing) return
        handler.removeCallbacks(rotatePhrase)
        val phrase = binding.actionOverlayPhrase
        phrase.animate().cancel()
        phrase.animate()
            .alpha(0f)
            .scaleX(0.92f)
            .scaleY(0.92f)
            .setDuration(motion.duration(140))
            .setInterpolator(AccelerateInterpolator())
            .withEndAction {
                if (!closing) {
                    showPhrase(res)
                }
            }
            .start()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
    }

    override fun dismiss() {
        if (closing) return
        if (motion == EditorMotion.OFF) return dismissNow()
        closing = true
        colorAnimator?.cancel()
        handler.removeCallbacksAndMessages(null)
        binding.root.animate()
            .alpha(0f)
            .setDuration(motion.duration(140))
            .setInterpolator(AccelerateInterpolator())
            .withEndAction {
                finishDismiss()
            }
            .start()
    }

    fun dismissNow() {
        closing = true
        binding.root.animate().cancel()
        colorAnimator?.cancel()
        handler.removeCallbacksAndMessages(null)
        finishDismiss()
    }

    private fun finishDismiss() {
        binding.actionOverlayPhrase.animate().cancel()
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
                .setDuration(motion.duration(220))
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    companion object {
        private const val PHRASE_INTERVAL_MS = 3200L
    }
}
