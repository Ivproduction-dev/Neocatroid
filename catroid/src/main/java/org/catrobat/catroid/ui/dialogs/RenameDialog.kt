package org.catrobat.catroid.ui.dialogs

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import org.catrobat.catroid.R

class RenameDialog(
    context: Context,
    titleRes: Int,
    hintRes: Int,
    currentName: String,
    private val existingNames: List<String>,
    private val onRename: OnRenameListener
) : ProjectFilesCardDialog(context) {

    fun interface OnRenameListener {
        fun onRename(name: String)
    }

    init {
        val root = layoutInflater.inflate(R.layout.dialog_rename, null)
        setCardContent(root)
        root.findViewById<TextView>(R.id.rename_title).setText(titleRes)
        val input = root.findViewById<EditText>(R.id.rename_input)
        val error = root.findViewById<TextView>(R.id.rename_error)
        val ok = root.findViewById<View>(R.id.rename_ok)
        input.setHint(hintRes)
        input.setText(currentName)
        input.setSelection(currentName.length)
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
        root.findViewById<View>(R.id.rename_cancel).setOnClickListener { dismissAnimated() }
        ok.setOnClickListener {
            val name = input.text.toString().trim()
            if (name.isEmpty() || existingNames.any { it == name }) return@setOnClickListener
            dismissAnimated { onRename.onRename(name) }
        }
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        input.requestFocus()
    }
}
