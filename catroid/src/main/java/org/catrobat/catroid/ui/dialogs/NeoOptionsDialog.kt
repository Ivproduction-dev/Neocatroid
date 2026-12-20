package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.google.android.material.card.MaterialCardView
import org.catrobat.catroid.R

class NeoOptionsDialog(context: Context) : ProjectFilesCardDialog(context) {

    private val titleView: TextView
    private val messageView: TextView
    private val contentView: LinearLayout
    private val progressView: ProgressBar
    private val buttonsView: View
    private val positiveView: TextView
    private val negativeView: TextView

    init {
        val root = layoutInflater.inflate(R.layout.dialog_neo_options, null)
        setCardContent(root)
        titleView = root.findViewById(R.id.neo_options_title)
        messageView = root.findViewById(R.id.neo_options_message)
        contentView = root.findViewById(R.id.neo_options_content)
        progressView = root.findViewById(R.id.neo_options_progress)
        buttonsView = root.findViewById(R.id.neo_options_buttons)
        positiveView = root.findViewById(R.id.neo_options_positive)
        negativeView = root.findViewById(R.id.neo_options_negative)
    }

    fun setTitleText(text: CharSequence): NeoOptionsDialog {
        titleView.text = text
        titleView.visibility = View.VISIBLE
        return this
    }

    fun setTitleText(resId: Int): NeoOptionsDialog = setTitleText(context.getString(resId))

    fun setMessageText(text: CharSequence): NeoOptionsDialog {
        messageView.text = text
        messageView.visibility = View.VISIBLE
        return this
    }

    fun setMessageText(resId: Int): NeoOptionsDialog = setMessageText(context.getString(resId))

    fun addCustomView(view: View): NeoOptionsDialog {
        contentView.addView(
            view,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        return this
    }

    fun addItem(text: CharSequence, action: () -> Unit): NeoOptionsDialog {
        val density = context.resources.displayMetrics.density
        val card = MaterialCardView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (4 * density).toInt()
                bottomMargin = (4 * density).toInt()
            }
            radius = 10 * density
            cardElevation = 0f
            setCardBackgroundColor(context.getColor(R.color.surface_card_pressed))
            isClickable = true
            isFocusable = true
            foreground = context.getDrawable(
                android.R.drawable.list_selector_background
            )
            setOnClickListener { dismissAnimated { action() } }
        }
        val label = TextView(context).apply {
            this.text = text
            textSize = 16f
            setTextColor(context.getColor(R.color.solid_white))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            val pad = (14 * density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        card.addView(label)
        contentView.addView(card)
        return this
    }

    fun setPositive(text: CharSequence, action: (() -> Unit)? = null): NeoOptionsDialog {
        buttonsView.visibility = View.VISIBLE
        positiveView.text = text
        positiveView.visibility = View.VISIBLE
        positiveView.setOnClickListener { dismissAnimated { action?.invoke() } }
        return this
    }

    fun setPositive(resId: Int, action: (() -> Unit)? = null): NeoOptionsDialog =
        setPositive(context.getString(resId), action)

    fun setNegative(text: CharSequence, action: (() -> Unit)? = null): NeoOptionsDialog {
        buttonsView.visibility = View.VISIBLE
        negativeView.text = text
        negativeView.visibility = View.VISIBLE
        negativeView.setOnClickListener { dismissAnimated { action?.invoke() } }
        return this
    }

    fun setNegative(resId: Int, action: (() -> Unit)? = null): NeoOptionsDialog =
        setNegative(context.getString(resId), action)

    fun setProgress(max: Int, progress: Int): NeoOptionsDialog {
        progressView.visibility = View.VISIBLE
        progressView.max = max
        progressView.progress = progress
        return this
    }

    fun setOutsideTapCloses(closes: Boolean): NeoOptionsDialog {
        if (!closes) {
            onOutsideTap = { }
            setCancelable(false)
        }
        return this
    }
}
