package org.catrobat.catroid.ui.dialogs

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.animation.EditorMotion

abstract class ProjectFilesCardDialog(context: Context) :
    Dialog(context, R.style.NeoCatroid_Dialog_ProjectFilesActions) {

    private var scrim: View? = null
    private var card: View? = null
    private var closing = false
    protected val motion = EditorMotion.from(context)
    private val closeAfterCreation = Runnable { dismissImmediately() }

    protected var onOutsideTap: (() -> Unit)? = null

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setCancelable(true)
        setCanceledOnTouchOutside(false)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }

    protected val dialogScrim: View?
        get() = scrim

    protected val dialogCard: View?
        get() = card

    protected fun beginClosing(): Boolean {
        if (closing) return false
        closing = true
        return true
    }

    protected fun dismissImmediately() {
        if (isShowing) dismiss()
    }

    protected fun finishCreation(indicator: View, create: () -> Unit) {
        val started = SystemClock.uptimeMillis()
        val card = dialogCard
        if (motion.feedbackMs > 0) {
            card?.animate()?.cancel()
            card?.animate()?.alpha(0f)?.setDuration(motion.duration(120))?.start()
            indicator.visibility = View.VISIBLE
        }
        create()
        val remaining = motion.remaining(started)
        if (remaining == 0L || card == null || !isShowing) {
            dismissImmediately()
            return
        }
        val fadeMs = minOf(remaining, motion.duration(120))
        indicator.animate().alpha(0f).setStartDelay(remaining - fadeMs).setDuration(fadeMs).start()
        dialogScrim?.animate()?.alpha(0f)?.setStartDelay(remaining - fadeMs)?.setDuration(fadeMs)?.start()
        card.postDelayed(closeAfterCreation, remaining)
    }

    override fun onStop() {
        card?.removeCallbacks(closeAfterCreation)
        super.onStop()
    }

    protected fun setCardContent(root: View) {
        setContentView(root)
        scrim = root.findViewById(R.id.actions_dialog_scrim)
        card = root.findViewById(R.id.actions_dialog_card)
        scrim?.setOnClickListener { onOutsideTap?.invoke() ?: dismissAnimated() }
    }

    override fun show() {
        super.show()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        if (motion == EditorMotion.OFF) return
        val scrim = this.scrim ?: return
        val card = this.card ?: return
        scrim.alpha = 0f
        card.alpha = 0f
        card.scaleX = 0.94f
        card.scaleY = 0.94f
        scrim.animate()
            .alpha(1f)
            .setDuration(motion.duration(180))
            .setInterpolator(DecelerateInterpolator())
            .start()
        card.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(motion.duration(220))
            .setInterpolator(android.view.animation.OvershootInterpolator(0.9f))
            .start()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        onOutsideTap?.invoke() ?: dismissAnimated()
    }

    fun dismissAnimated(then: (() -> Unit)? = null) {
        if (!beginClosing()) return
        val scrim = this.scrim
        val card = this.card
        if (motion == EditorMotion.OFF || scrim == null || card == null || !isShowing) {
            dismissImmediately()
            then?.invoke()
            return
        }
        scrim.animate().cancel()
        card.animate().cancel()
        scrim.animate()
            .alpha(0f)
            .setDuration(motion.duration(140))
            .setInterpolator(AccelerateInterpolator())
            .start()
        card.animate()
            .alpha(0f)
            .scaleX(0.96f)
            .scaleY(0.96f)
            .setDuration(motion.duration(140))
            .setInterpolator(AccelerateInterpolator())
            .withEndAction { dismissImmediately() }
            .start()
        then?.invoke()
    }
}
