package org.catrobat.catroid.content.actions

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.annotation.VisibleForTesting
import com.badlogic.gdx.scenes.scene2d.Action
import org.catrobat.catroid.CatroidApplication
import org.catrobat.catroid.R
import org.catrobat.catroid.common.Constants
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.InterpretationException
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.stage.StageActivity
import org.catrobat.catroid.stage.StageActivity.IntentListener
import org.catrobat.catroid.utils.Utils
import java.io.File
import java.io.IOException
import java.util.ArrayList

open class WriteVariableToFileAction : Action(), IntentListener {
    var scope: Scope? = null
    var formula: Formula? = null
    var userVariable: UserVariable? = null

    private var started = false
    @Volatile private var complete = false
    private var waitingForPicker = false
    private var fileName: String? = null
    private var content = ""

    override fun act(delta: Float): Boolean {
        if (started) return complete
        started = true
        if (userVariable == null || formula == null) {
            complete = true
            return true
        }
        try {
            createAndWriteToFile()
        } catch (exception: InterpretationException) {
            Log.d(javaClass.simpleName, "Could not interpret file name", exception)
            complete = true
        }
        return complete
    }

    override fun restart() {
        started = false
        complete = false
        waitingForPicker = false
        fileName = null
        content = ""
        super.restart()
    }

    @VisibleForTesting
    fun createAndWriteToFile() {
        val targetName = getFileName()
        content = when (val value = userVariable?.value ?: 0) {
            is Double -> if (value.isFinite()) {
                java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
            } else value.toString()
            else -> value.toString()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val handler = StageActivity.messageHandler
            if (handler == null) {
                complete = true
                return
            }
            waitingForPicker = true
            handler.obtainMessage(StageActivity.REGISTER_INTENT, arrayListOf(this)).sendToTarget()
        } else {
            createFile(targetName)?.let { file ->
                if (writeToFile(file, content)) showSuccessMessage(file.name)
            }
            complete = true
        }
    }

    @VisibleForTesting
    open fun createFile(fileName: String): File? {
        return try {
            val directory = Constants.EXTERNAL_STORAGE_ROOT_EXPORT_DIRECTORY
            if (!directory.exists() && !directory.mkdirs()) return null
            val file = File(directory, fileName)
            if (file.exists() || file.createNewFile()) file else null
        } catch (e: IOException) {
            Log.e(javaClass.simpleName, "Could not create file: $fileName", e)
            null
        }
    }

    @VisibleForTesting
    fun writeToFile(file: File, content: String): Boolean {
        return try {
            file.writeText(content)
            true
        } catch (e: IOException) {
            Log.e(javaClass.simpleName, "Could not write variable value to storage.")
            false
        }
    }

    private fun getFileName(): String {
        fileName?.let { return it }
        val sanitized = Utils.sanitizeFileName(formula?.interpretString(scope))
        return (if (sanitized.endsWith(Constants.TEXT_FILE_EXTENSION)) sanitized
            else sanitized + Constants.TEXT_FILE_EXTENSION).also { fileName = it }
    }

    private fun showSuccessMessage(fileName: String) {
        val handler = StageActivity.messageHandler ?: return
        val context = StageActivity.activeStageActivity?.get()
            ?: CatroidApplication.getAppContext() ?: return
        val message = context.getString(R.string.brick_write_variable_to_file_success, fileName)
        val params = ArrayList<Any>(listOf(message))
        handler.obtainMessage(StageActivity.SHOW_TOAST, params).sendToTarget()
    }

    private fun writeToUri(uri: Uri, content: String) {
        try {
            val contentResolver = StageActivity.activeStageActivity?.get()?.contentResolver
                ?: CatroidApplication.getAppContext()?.contentResolver ?: return
            val stream = contentResolver.openOutputStream(uri, "wt")
                ?: throw IOException("Document provider did not open an output stream")
            stream.use { it.write(content.toByteArray(Charsets.UTF_8)) }
            showSuccessMessage(getFileName())
        } catch (e: IOException) {
            Log.e(javaClass.simpleName, "Could not write variable value to storage.")
        } catch (exception: SecurityException) {
            Log.w(javaClass.simpleName, "Document write permission was denied", exception)
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun getTargetIntent(): Intent {
        val fileName = getFileName()
        val context = StageActivity.activeStageActivity?.get()?.context
        val title = context?.getString(R.string.brick_write_variable_to_file_top) ?: ""
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_TITLE, fileName)
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, Environment.DIRECTORY_DOWNLOADS)
        }
        return Intent.createChooser(intent, title)
    }

    override fun onIntentResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (!waitingForPicker) return false
        try {
            if (resultCode == Activity.RESULT_OK) {
                data?.data?.let { writeToUri(it, content) }
            }
        } finally {
            waitingForPicker = false
            complete = true
        }
        return true
    }
}
