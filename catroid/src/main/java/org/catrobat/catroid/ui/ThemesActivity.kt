/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.Toolbar
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.dialogs.ProjectFilesActionOverlay
import org.catrobat.catroid.ui.animation.EditorMotion
import org.catrobat.catroid.ui.dialogs.ThemeActionsDialog
import org.catrobat.catroid.ui.theme.NeoThemeException
import org.catrobat.catroid.ui.theme.ThemeManager
import org.catrobat.catroid.ui.theme.ThemeManager.ThemeEntry
import org.catrobat.catroid.ui.theme.ThemePalette
import org.catrobat.catroid.ui.theme.ThemesAdapter

class ThemesActivity : BaseActivity() {

    private lateinit var adapter: ThemesAdapter
    private var applyOverlay: ProjectFilesActionOverlay? = null
    private var paletteSnapshot: ThemePalette = ThemePalette.DEFAULT
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_themes)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setTitle(R.string.settings_themes_title)

        paletteSnapshot = ThemeManager.currentPalette

        adapter = ThemesAdapter(
            entries = ThemeManager.listThemes(this),
            selectedId = ThemeManager.selectedId(this),
            onClick = { onCubeClicked(it) },
            onDoubleClick = { copyThemeName(it) },
            onMenuClick = { entry, anchor -> showThemeMenu(entry, anchor) }
        )

        val recycler = findViewById<RecyclerView>(R.id.theme_recycler)
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        findViewById<FloatingActionButton>(R.id.theme_add).setOnClickListener {
            ThemeActionsDialog(
                this,
                onImport = { launchImportPicker() },
                onCreateTheme = { openThemeEditor(null) }
            ).show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (paletteSnapshot != ThemeManager.currentPalette) {
            recreate()
        } else {
            refresh()
        }
    }

    private fun refresh() {
        adapter.update(ThemeManager.listThemes(this), ThemeManager.selectedId(this))
    }

    private fun onCubeClicked(entry: ThemeEntry) {
        if (entry.id == ThemeManager.selectedId(this)) {
            return
        }
        val palette = if (entry.isDefault) ThemePalette.DEFAULT else entry.palette
        if (applyOverlay != null) return
        val motion = EditorMotion.from(this)
        val started = android.os.SystemClock.uptimeMillis()
        if (motion.feedbackMs == 0L) {
            ThemeManager.applyTheme(this, entry)
            recreate()
            return
        }
        val overlay = ProjectFilesActionOverlay(
            this,
            R.string.theme_applying_progress,
            palette.background
        )
        applyOverlay = overlay
        overlay.show()
        ThemeManager.applyTheme(this, entry)
        handler.postDelayed({
            applyOverlay?.dismissNow()
            applyOverlay = null
            recreate()
        }, motion.remaining(started))
    }

    private fun showThemeMenu(entry: ThemeEntry, anchor: android.view.View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, getString(R.string.delete))
        popup.menu.add(0, 2, 1, getString(R.string.project_files_menu_rename))
        popup.menu.add(0, 3, 2, getString(R.string.edit))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> confirmDelete(entry)
                2 -> showRenameDialog(entry)
                3 -> openThemeEditor(entry.id)
            }
            true
        }
        popup.show()
    }

    private fun confirmDelete(entry: ThemeEntry) {
        AlertDialog.Builder(this)
            .setTitle(entry.palette.name ?: entry.id.substringBeforeLast('.'))
            .setMessage(R.string.theme_delete_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                val wasSelected = ThemeManager.selectedId(this) == entry.id
                ThemeManager.deleteTheme(this, entry)
                if (wasSelected) {
                    recreate()
                } else {
                    refresh()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showRenameDialog(entry: ThemeEntry) {
        val input = EditText(this).apply {
            setText(entry.palette.name ?: entry.id.substringBeforeLast('.'))
            setSelection(text.length)
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.project_files_menu_rename)
            .setView(input)
            .setPositiveButton(R.string.ok) { _, _ ->
                val renamed = ThemeManager.renameTheme(this, entry, input.text.toString())
                if (renamed == null) {
                    Toast.makeText(this, R.string.theme_rename_error, Toast.LENGTH_SHORT).show()
                } else {
                    refresh()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openThemeEditor(themeId: String?) {
        val intent = Intent(this, ThemeEditorActivity::class.java)
        if (themeId != null) {
            intent.putExtra(ThemeEditorActivity.EXTRA_THEME_ID, themeId)
        }
        startActivity(intent)
    }

    private fun copyThemeName(entry: ThemeEntry) {
        val name = if (entry.isDefault) {
            getString(R.string.theme_default_name)
        } else {
            entry.palette.name ?: entry.id.substringBeforeLast('.')
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("theme", name))
        Toast.makeText(this, R.string.project_files_name_copied, Toast.LENGTH_SHORT).show()
    }

    private fun launchImportPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQUEST_IMPORT_THEME)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_IMPORT_THEME && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                ThemeManager.importFromUri(this, uri)
                refresh()
                Toast.makeText(this, R.string.theme_import_success, Toast.LENGTH_SHORT).show()
            } catch (e: NeoThemeException) {
                showImportError(e.message)
            } catch (e: Exception) {
                showImportError(e.message)
            }
        }
    }

    private fun showImportError(detail: String?) {
        Toast.makeText(
            this,
            getString(R.string.theme_import_error, detail ?: ""),
            Toast.LENGTH_LONG
        ).show()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        applyOverlay?.dismissNow()
        applyOverlay = null
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_IMPORT_THEME = 4711
    }
}
