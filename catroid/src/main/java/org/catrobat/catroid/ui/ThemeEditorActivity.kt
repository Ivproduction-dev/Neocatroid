package org.catrobat.catroid.ui

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.Toolbar
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.theme.ThemeManager

class ThemeEditorActivity : BaseActivity() {

    private lateinit var editor: EditText
    private lateinit var lineNumbers: TextView
    private var themeId: String? = null
    private var updatingText = false
    private var saving = false
    private var saved = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_theme_editor)

        themeId = intent.getStringExtra(EXTRA_THEME_ID)
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        supportActionBar?.setDisplayShowHomeEnabled(false)
        toolbar.setNavigationIcon(R.drawable.ic_se_back)
        toolbar.setNavigationOnClickListener { saveAndFinish() }

        editor = findViewById(R.id.theme_text)
        lineNumbers = findViewById(R.id.theme_line_numbers)

        val text = themeId?.let { ThemeManager.themeText(this, it) }
            ?: ThemeManager.defaultTemplateText()
        editor.setText(text)
        editor.setSelection(0)
        updateLineNumbers(text)

        editor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (updatingText) return
                val value = s?.toString() ?: return
                if (lineCount(value) > MAX_LINES) {
                    val cut = cutToLines(value, MAX_LINES)
                    updatingText = true
                    editor.setText(cut)
                    editor.setSelection(cut.length)
                    updatingText = false
                    updateLineNumbers(cut)
                } else {
                    updateLineNumbers(value)
                }
            }
        })

        editor.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            lineNumbers.scrollTo(0, scrollY)
        }

        val content = findViewById<View>(R.id.theme_editor_content)
        content.alpha = 0f
        content.translationY = 8f * resources.displayMetrics.density
        content.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(180L)
            .start()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, MENU_SAVE, 0, R.string.theme_editor_save)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == MENU_SAVE) {
            saveAndFinish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onPause() {
        saveSilently()
        super.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        saveAndFinish()
    }

    private fun saveAndFinish() {
        if (saving) return
        saving = true
        try {
            val entry = ThemeManager.saveThemeText(this, editor.text.toString(), themeId)
            themeId = entry.id
            saved = true
            Toast.makeText(this, R.string.theme_saved, Toast.LENGTH_SHORT).show()
            finish()
        } catch (e: Exception) {
            saving = false
            Toast.makeText(
                this,
                getString(R.string.theme_save_error, e.message ?: ""),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun saveSilently() {
        if (saved || saving) return
        try {
            val entry = ThemeManager.saveThemeText(this, editor.text.toString(), themeId)
            themeId = entry.id
            saved = true
        } catch (e: Exception) {
        }
    }

    private fun updateLineNumbers(text: String) {
        val count = lineCount(text)
        lineNumbers.text = (1..count).joinToString("\n")
    }

    private fun lineCount(text: String): Int = text.count { it == '\n' } + 1

    private fun cutToLines(text: String, maxLines: Int): String {
        var newlines = 0
        for (index in text.indices) {
            if (text[index] == '\n') {
                newlines++
                if (newlines == maxLines) {
                    return text.substring(0, index)
                }
            }
        }
        return text
    }

    companion object {
        const val EXTRA_THEME_ID = "theme_id"
        private const val MENU_SAVE = 1
        private const val MAX_LINES = 50
    }
}
