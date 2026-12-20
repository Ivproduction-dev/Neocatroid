/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2024 The Catrobat Team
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
package org.catrobat.catroid.content.actions

import android.app.Activity
import android.content.Intent
import android.widget.Toast
import com.badlogic.gdx.scenes.scene2d.Action
import org.catrobat.catroid.CatroidApplication
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.stage.StageActivity
import java.io.File

class ExportProjectFileAction : Action() {
    var scope: Scope? = null
    var projectFileName: Formula? = null

    private var started = false
    @Volatile private var finished = false

    companion object {
        private const val REQUEST_CODE_EXPORT_FILE = 2014
    }

    override fun act(delta: Float): Boolean {
        if (!started) {
            started = true
            runExport()
        }
        return finished
    }

    private fun runExport() {
        val project = scope?.project
        if (project == null) {
            finished = true
            return
        }
        val context = CatroidApplication.getAppContext()
        val activity = StageActivity.activeStageActivity?.get()
        if (activity == null) {
            Toast.makeText(context, "Ошибка: не удалось получить доступ к Activity", Toast.LENGTH_SHORT).show()
            finished = true
            return
        }
        val fileName = projectFileName?.interpretString(scope)
        if (fileName.isNullOrEmpty()) {
            finished = true
            return
        }
        val sourceFile: File = project.getFile(fileName)
        if (!sourceFile.exists()) {
            finished = true
            return
        }
        activity.runOnUiThread {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_TITLE, fileName)
            }
            StageActivity.addIntentListener(object : StageActivity.IntentListener {
                override fun onIntentResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
                    if (requestCode != REQUEST_CODE_EXPORT_FILE) {
                        return false
                    }
                    if (resultCode == Activity.RESULT_OK && data?.data != null) {
                        try {
                            activity.contentResolver.openOutputStream(data.data!!)?.use { out ->
                                sourceFile.inputStream().use { input ->
                                    input.copyTo(out)
                                }
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                    finished = true
                    return true
                }

                override fun getTargetIntent(): Intent {
                    return Intent()
                }
            })
            activity.startActivityForResult(intent, REQUEST_CODE_EXPORT_FILE)
        }
    }

    override fun restart() {
        super.restart()
        started = false
        finished = false
    }

    override fun reset() {
        super.reset()
        started = false
        finished = false
        scope = null
        projectFileName = null
    }
}
