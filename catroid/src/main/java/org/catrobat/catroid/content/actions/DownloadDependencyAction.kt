package org.catrobat.catroid.content.actions

import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.io.HttpFileTransfer
import java.io.File

class DownloadDependencyAction : SceneFileAction() {
    var url: Formula? = null
    var destinationPath: Formula? = null

    internal override fun prepare(task: SceneFileTask): FileOperation? {
        val sc = scope ?: return null
        val address = url?.interpretString(sc)?.takeIf { it.isNotBlank() } ?: return null
        val path = destinationPath?.interpretString(sc)?.takeIf { it.isNotBlank() } ?: return null
        return {
            HttpFileTransfer.download(address, File(path), HttpFileTransfer.Destination.DEPENDENCY, job)
        }
    }

    override fun reset() {
        super.reset()
        url = null
        destinationPath = null
    }
}
