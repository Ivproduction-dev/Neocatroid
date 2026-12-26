package org.catrobat.catroid.ui.recyclerview.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import org.catrobat.catroid.io.asynctask.ImportResult
import org.catrobat.catroid.io.asynctask.ProjectUnZipperAndImporter

class ProjectImportViewModel : ViewModel() {
    data class Progress(val name: String, val percent: Int, val detail: String)

    private val current = MutableLiveData<Progress?>()
    private val completed = MutableLiveData<ImportResult?>()
    val progress: LiveData<Progress?> = current
    val result: LiveData<ImportResult?> = completed
    private var importer: ProjectUnZipperAndImporter? = null
    val cancelled get() = importer?.cancellation?.cancelled == true
    var awaitingPassword: List<Uri>? = null
    var detailsExpanded = false

    fun start(context: Context, uris: List<Uri>, name: String, password: String?) {
        if (importer != null) return
        awaitingPassword = null
        val app = context.applicationContext
        detailsExpanded = false
        current.value = Progress(name, 0, "import_step_prepare")
        var percent = 0
        val task = ProjectUnZipperAndImporter(
            onImportFinished = {
                current.value = null
                completed.value = it
            },
            password = password,
            onProgress = { value, detail ->
                percent = value.coerceIn(percent, 100)
                current.postValue(Progress(name, percent, detail))
            },
            contentResolver = app.contentResolver,
            importContext = app
        )
        importer = task
        task.unZipAndImportFromUris(uris)
    }

    fun cancel() {
        if (importer?.cancellation?.request() == true) current.value = current.value?.copy()
    }

    fun resolveVersion(accept: Boolean) {
        val directory = (completed.value as? ImportResult.UnsupportedVersion)?.projectDir ?: return
        if (accept) {
            completed.value = null
            current.value = Progress(directory.name, 75, "import_step_copy")
            importer?.continueImport(directory)
        } else {
            importer?.cancelImport(directory)
            consumeResult()
        }
    }

    fun consumeResult() {
        completed.value = null
        importer = null
    }

    override fun onCleared() {
        importer?.cancellation?.request()
        resolveVersion(false)
    }
}
