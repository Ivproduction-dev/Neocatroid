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
import android.widget.TextView
import com.google.android.material.loadingindicator.LoadingIndicator
import org.catrobat.catroid.R
import kotlin.random.Random

class NeoLaunchOverlay(
    context: Context,
    labelRes: Int,
    lightDim: Boolean = false
) : Dialog(context, R.style.NeoCatroid_Dialog_ProjectFilesActions) {

    private val handler = Handler(Looper.getMainLooper())
    private var closing = false
    private var factIndex = 0
    private var facts: Array<String> = emptyArray()
    private lateinit var factView: TextView

    private val rotateFact = object : Runnable {
        override fun run() {
            if (!isShowing || closing || facts.isEmpty()) return
            factView.animate()
                .alpha(0f)
                .setDuration(180L)
                .setInterpolator(AccelerateInterpolator())
                .withEndAction {
                    if (!isShowing || closing) return@withEndAction
                    factIndex = (factIndex + 1) % facts.size
                    factView.text = facts[factIndex]
                    factView.animate()
                        .alpha(1f)
                        .setDuration(220L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                    handler.postDelayed(this, FACT_INTERVAL_MS)
                }
                .start()
        }
    }

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = layoutInflater.inflate(
            if (lightDim) R.layout.dialog_neo_launch_light else R.layout.dialog_neo_launch, null)
        setContentView(root)
        setCancelable(false)
        setCanceledOnTouchOutside(false)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        root.findViewById<TextView>(R.id.neo_launch_label).setText(labelRes)
        factView = root.findViewById(R.id.neo_launch_fact)
        facts = context.resources.getStringArray(R.array.loading_facts)
        if (facts.isNotEmpty()) {
            factIndex = Random.nextInt(facts.size)
            factView.text = facts[factIndex]
        } else {
            factView.visibility = View.GONE
        }
    }

    override fun show() {
        super.show()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val root = findViewById<View>(R.id.neo_launch_root)
        root.alpha = 0f
        root.animate()
            .alpha(1f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        findViewById<LoadingIndicator>(R.id.neo_launch_indicator).show()
        if (facts.isNotEmpty()) {
            handler.postDelayed(rotateFact, FACT_INTERVAL_MS)
        }
    }

    fun dismissSequentially(then: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        handler.removeCallbacksAndMessages(null)
        val root = findViewById<View>(R.id.neo_launch_root)
        val indicator = findViewById<View>(R.id.neo_launch_indicator)
        val label = findViewById<View>(R.id.neo_launch_label)
        if (root == null) {
            super.dismiss()
            then?.invoke()
            return
        }
        indicator?.animate()?.alpha(0f)?.setDuration(180L)
            ?.setInterpolator(AccelerateInterpolator())
            ?.withEndAction {
                label?.animate()?.alpha(0f)?.setDuration(180L)
                    ?.setInterpolator(AccelerateInterpolator())?.start()
                factView.animate().alpha(0f).setDuration(180L)
                    .setInterpolator(AccelerateInterpolator())
                    .withEndAction {
                        root.animate().alpha(0f).setDuration(220L)
                            .setInterpolator(AccelerateInterpolator())
                            .withEndAction {
                                findViewById<LoadingIndicator>(R.id.neo_launch_indicator)?.hide()
                                if (isShowing) super.dismiss()
                                then?.invoke()
                            }
                            .start()
                    }
                    .start()
            }?.start()
    }

    override fun dismiss() {
        if (closing) return
        closing = true
        handler.removeCallbacksAndMessages(null)
        val root = findViewById<View>(R.id.neo_launch_root)
        if (root == null) {
            super.dismiss()
            return
        }
        root.animate()
            .alpha(0f)
            .setDuration(180L)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction {
                findViewById<LoadingIndicator>(R.id.neo_launch_indicator)?.hide()
                if (isShowing) super.dismiss()
            }
            .start()
    }

    companion object {
        private const val FACT_INTERVAL_MS = 6000L
    }
}
