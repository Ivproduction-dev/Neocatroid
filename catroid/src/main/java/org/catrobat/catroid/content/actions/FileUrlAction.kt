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

import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.catrobat.catroid.CatroidApplication
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.io.HttpFileTransfer
import org.catrobat.catroid.io.HttpStatusException
import org.catrobat.catroid.stage.StageActivity
import org.catrobat.paintroid.common.PERMISSION_EXTERNAL_STORAGE_SAVE
import java.io.IOException

class FileUrlAction : UrlDownloadAction(projectFile = false)

abstract class UrlDownloadAction(private val projectFile: Boolean) : SceneFileAction() {
    var url: Formula? = null
    var name: Formula? = null

    internal override fun prepare(task: SceneFileTask): FileOperation? {
        val sc = scope ?: return null
        val project = sc.project
        if (projectFile && project == null) return null
        val address = url?.interpretString(sc)?.takeIf { it.isNotBlank() } ?: return null
        val fileName = getName(name) ?: "fileFromUrl.jpg"
        val activity = StageActivity.activeStageActivity.get()
        activity?.runOnUiThread {
            if (ContextCompat.checkSelfPermission(
                    CatroidApplication.getAppContext(),
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    activity,
                    arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    PERMISSION_EXTERNAL_STORAGE_SAVE
                )
            }
        }
        return {
            try {
                val target = if (projectFile) requireNotNull(project).getFile(fileName)
                    else publicDownloadFile(fileName, absolute = false)
                HttpFileTransfer.download(address, target, HttpFileTransfer.Destination.LEGACY, job)
            } catch (error: HttpStatusException) {
                onComplete = { showToast("Ошибка: ${error.status}") }
                throw error
            } catch (error: IOException) {
                if (!projectFile) onComplete = { showToast("Ошибка при загрузке файла: ${error.message}") }
                throw error
            }
        }
    }

    fun getName(inputName: Formula?): String? {
        inputName?.let { inname ->
            var name = inname.interpretString(scope)
            val lastDotIndex = name.lastIndexOf('.')
            if(lastDotIndex <= 0 || lastDotIndex >= name.length - 1) {
                name += ".jpg"
            }
            return name
        }
        return null
    }

    fun showToast(toast: String) {
        val params = ArrayList<Any>(listOf(toast))
        StageActivity.messageHandler.obtainMessage(StageActivity.SHOW_TOAST, params).sendToTarget()
    }

    override fun reset() {
        super.reset()
        url = null
        name = null
    }
}
