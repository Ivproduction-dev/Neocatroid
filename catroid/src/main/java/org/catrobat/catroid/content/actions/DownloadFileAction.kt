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

import android.os.Environment
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.io.HttpFileTransfer
import org.catrobat.catroid.utils.Utils
import java.io.File

class DownloadFileAction : SceneFileAction(reportProgress = true) {
    var url: Formula? = null
    var fileName: Formula? = null

    internal override fun prepare(task: SceneFileTask): FileOperation? {
        val sc = scope ?: return null
        val address = url?.interpretString(sc)?.takeIf { it.isNotBlank() } ?: return null
        val name = Utils.sanitizeFileName(fileName?.interpretString(sc) ?: "download")
        return downloadToPublicFolder(address, name, absolute = false)
    }

    override fun reset() {
        super.reset()
        url = null
        fileName = null
    }
}

internal fun publicDownloadFile(path: String, absolute: Boolean): File {
    val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    val target = if (absolute) File(path) else File(downloads, path)
    require(target.canonicalPath.startsWith(downloads.canonicalPath + File.separator)) {
        "Destination is outside Downloads"
    }
    return target
}

internal fun downloadToPublicFolder(address: String, path: String, absolute: Boolean): FileOperation = {
    val target = publicDownloadFile(path, absolute)
    HttpFileTransfer.download(address, target, HttpFileTransfer.Destination.DOWNLOADS, job) { status, percent ->
        DownloadState.report(job, status, percent)
    }
}
