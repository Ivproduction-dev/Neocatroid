package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import org.catrobat.catroid.R
import kotlin.random.Random

class CreateObjectNameDialog(
    context: Context,
    initialName: String,
    private val existingNames: List<String>,
    private val showVisualPlace: Boolean,
    private val emptyObject: Boolean,
    private val onVisualPlace: () -> Unit,
    private val onCreate: (String, Boolean) -> Unit,
    private val onCancelCreate: () -> Unit
) : ProjectFilesCardDialog(context) {

    private val handler = Handler(Looper.getMainLooper())
    private var finished = false
    private var visualSwitch: Switch? = null

    val isVisualPlaceChecked: Boolean
        get() = visualSwitch?.isChecked == true

    init {
        val root = layoutInflater.inflate(R.layout.dialog_create_object_name, null)
        setCardContent(root)
        onOutsideTap = { cancelCreate() }
        val input = root.findViewById<EditText>(R.id.create_object_name_input)
        val error = root.findViewById<TextView>(R.id.create_object_name_error)
        val ok = root.findViewById<View>(R.id.create_object_name_ok)
        val visualRow = root.findViewById<View>(R.id.create_object_visual_row)
        val note = root.findViewById<TextView>(R.id.create_object_name_note)
        visualSwitch = root.findViewById(R.id.create_object_visual_switch)
        input.setText(initialName)
        input.setSelection(initialName.length)
        if (showVisualPlace) {
            visualRow.visibility = View.VISIBLE
            note.visibility = View.GONE
        } else {
            visualRow.visibility = View.GONE
            if (emptyObject) {
                note.setText(R.string.new_empty_sprite_note)
                note.visibility = View.VISIBLE
            } else {
                note.visibility = View.GONE
            }
        }
        visualSwitch?.setOnClickListener { view ->
            val switch = view as Switch
            switch.isChecked = !switch.isChecked
            if (finished) return@setOnClickListener
            onVisualPlace()
        }
        fun validate() {
            val name = input.text.toString().trim()
            val duplicate = existingNames.any { it == name }
            error.visibility = if (duplicate) View.VISIBLE else View.GONE
            if (duplicate) {
                error.setText(R.string.name_already_exists)
            }
            ok.isEnabled = name.isNotEmpty() && !duplicate
            ok.alpha = if (ok.isEnabled) 1f else 0.4f
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                validate()
            }
        })
        validate()
        root.findViewById<View>(R.id.create_object_name_cancel).setOnClickListener { cancelCreate() }
        ok.setOnClickListener {
            val name = input.text.toString().trim()
            if (finished || name.isEmpty() || existingNames.any { it == name }) {
                return@setOnClickListener
            }
            startCreating(root, name)
        }
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        input.requestFocus()
    }

    fun setVisualPlaceChecked(checked: Boolean) {
        visualSwitch?.isChecked = checked
    }

    private fun cancelCreate() {
        if (finished) return
        finished = true
        dismissAnimated { onCancelCreate() }
    }

    private fun startCreating(root: View, name: String) {
        if (!beginClosing()) return
        finished = true
        val card = dialogCard ?: return
        val scrim = dialogScrim
        val morph = root.findViewById<View>(R.id.create_object_morph)
        val placeVisually = isVisualPlaceChecked
        card.animate().cancel()
        card.animate()
            .alpha(0f)
            .scaleX(0.96f)
            .scaleY(0.96f)
            .setDuration(180L)
            .setInterpolator(AccelerateInterpolator())
            .start()
        morph.alpha = 0f
        morph.visibility = View.VISIBLE
        morph.animate()
            .alpha(1f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        val waitMs = Random.nextLong(300L, 2001L)
        handler.postDelayed({
            if (!isShowing) return@postDelayed
            onCreate(name, placeVisually)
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
