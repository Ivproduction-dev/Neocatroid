package org.catrobat.catroid.ui.dialogs

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import org.catrobat.catroid.R

abstract class ProjectFilesCardDialog(context: Context) :
    Dialog(context, R.style.NeoCatroid_Dialog_ProjectFilesActions) {

    private var scrim: View? = null
    private var card: View? = null
    private var closing = false
    private var pendingAction: (() -> Unit)? = null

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

    protected fun setCardContent(root: View) {
        setContentView(root)
        scrim = root.findViewById(R.id.actions_dialog_scrim)
        card = root.findViewById(R.id.actions_dialog_card)
        scrim?.setOnClickListener { onOutsideTap?.invoke() ?: dismissAnimated() }
    }

    override fun show() {
        super.show()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val scrim = this.scrim ?: return
        val card = this.card ?: return
        scrim.alpha = 0f
        card.alpha = 0f
        card.scaleX = 0.94f
        card.scaleY = 0.94f
        scrim.animate()
            .alpha(1f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        card.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        onOutsideTap?.invoke() ?: dismissAnimated()
    }

    fun dismissAnimated(then: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        pendingAction = then
        val scrim = this.scrim ?: return
        val card = this.card ?: return
        scrim.animate().cancel()
        card.animate().cancel()
        scrim.animate()
            .alpha(0f)
            .setDuration(150L)
            .setInterpolator(AccelerateInterpolator())
            .start()
        card.animate()
            .alpha(0f)
            .scaleX(0.96f)
            .scaleY(0.96f)
            .setDuration(150L)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction {
                if (isShowing) dismiss()
                val action = pendingAction
                pendingAction = null
                action?.invoke()
            }
            .start()
    }
}
