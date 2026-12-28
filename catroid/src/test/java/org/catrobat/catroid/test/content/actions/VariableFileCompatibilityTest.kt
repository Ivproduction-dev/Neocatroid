package org.catrobat.catroid.test.content.actions

import android.app.Activity
import android.app.Application
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.SparseArray
import org.catrobat.catroid.content.actions.ReadVariableFromFileAction
import org.catrobat.catroid.content.actions.WriteVariableToFileAction
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.stage.StageActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import java.io.File
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.lang.ref.WeakReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class VariableFileCompatibilityTest {
    @get:Rule val temporary = TemporaryFolder()
    private var previousHandler: Handler? = null
    private var previousActivity: WeakReference<StageActivity>? = null
    private var previousIntentListeners: SparseArray<StageActivity.IntentListener>? = null

    @Before
    fun setUp() {
        previousHandler = StageActivity.messageHandler
        previousActivity = StageActivity.activeStageActivity
        previousIntentListeners = StageActivity.intentListeners
        StageActivity.intentListeners = SparseArray()
        StageActivity.messageHandler = null
    }

    @After
    fun tearDown() {
        StageActivity.messageHandler = previousHandler
        StageActivity.activeStageActivity = previousActivity
        StageActivity.intentListeners = previousIntentListeners
    }

    @Test
    fun writeCompletesBeforeReadAndFormatsWholeDouble() {
        val file = File(temporary.root, "score.txt")
        file.writeText("old")
        val writer = object : WriteVariableToFileAction() {
            override fun createFile(fileName: String): File = file
        }.apply {
            formula = Formula("score")
            userVariable = UserVariable("score", 3.0)
        }
        val target = UserVariable("read")
        val reader = object : ReadVariableFromFileAction() {
            override fun getFile(fileName: String): File = file
        }.apply {
            formula = Formula("score")
            userVariable = target
        }

        assertTrue(writer.act(0f))
        assertTrue(reader.act(0f))

        assertEquals("3", file.readText())
        assertEquals(3.0, target.value)
    }

    @Test
    fun restartDoesNotCancelCompletedWriteAndUsesNewValue() {
        val file = File(temporary.root, "score.txt")
        val value = UserVariable("score", 3.0)
        val writer = object : WriteVariableToFileAction() {
            override fun createFile(fileName: String): File = file
        }.apply {
            formula = Formula("score")
            userVariable = value
        }
        writer.act(0f)
        writer.restart()
        assertEquals("3", file.readText())
        value.value = 4.0

        assertTrue(writer.act(0f))

        assertEquals("4", file.readText())
    }

    @Test
    fun filenameWithAnotherExtensionStillGetsTxtSuffix() {
        var actualName = ""
        val writer = object : WriteVariableToFileAction() {
            override fun createFile(fileName: String): File? {
                actualName = fileName
                return null
            }
        }.apply {
            formula = Formula("score.data")
            userVariable = UserVariable("score", 3.0)
        }

        writer.act(0f)

        assertEquals("score.data.txt", actualName)
    }

    @Test
    @Config(sdk = [31])
    fun writerWaitsForSafAndCompletesOnCancelWithoutData() {
        StageActivity.messageHandler = Handler(Looper.getMainLooper())
        val writer = WriteVariableToFileAction().apply {
            formula = Formula("score")
            userVariable = UserVariable("score", 3.0)
        }

        assertFalse(writer.act(0f))
        writer.onIntentResult(7, Activity.RESULT_CANCELED, null)

        assertTrue(writer.act(0f))
    }

    @Test
    @Config(sdk = [31])
    fun readerWaitsForSafAndCompletesOnCancelWithoutData() {
        StageActivity.messageHandler = Handler(Looper.getMainLooper())
        val reader = ReadVariableFromFileAction().apply {
            formula = Formula("score")
            userVariable = UserVariable("score")
        }

        assertFalse(reader.act(0f))
        reader.onIntentResult(7, Activity.RESULT_CANCELED, null)

        assertTrue(reader.act(0f))
    }

    @Test
    @Config(sdk = [31])
    fun stageDeliversCancellationWithoutIntentToWaitingWriter() {
        StageActivity.messageHandler = Handler(Looper.getMainLooper())
        val activity = Robolectric.buildActivity(StageActivity::class.java).get()
        val writer = WriteVariableToFileAction().apply {
            formula = Formula("score")
            userVariable = UserVariable("score", 3.0)
        }
        assertFalse(writer.act(0f))
        StageActivity.intentListeners.put(7421, writer)

        activity.onActivityResult(7421, Activity.RESULT_CANCELED, null)

        assertTrue(writer.act(0f))
        assertEquals(0, StageActivity.intentListeners.size())
    }

    @Test
    @Config(sdk = [31])
    fun stageDeliversCancellationWithoutIntentToWaitingReader() {
        StageActivity.messageHandler = Handler(Looper.getMainLooper())
        val activity = Robolectric.buildActivity(StageActivity::class.java).get()
        val reader = ReadVariableFromFileAction().apply {
            formula = Formula("score")
            userVariable = UserVariable("score")
        }
        assertFalse(reader.act(0f))
        StageActivity.intentListeners.put(7422, reader)

        activity.onActivityResult(7422, Activity.RESULT_CANCELED, null)

        assertTrue(reader.act(0f))
        assertEquals(0, StageActivity.intentListeners.size())
    }

    @Test
    @Config(sdk = [31])
    fun safWritesCapturedValueBeforeCompleting() {
        StageActivity.messageHandler = Handler(Looper.getMainLooper())
        val activity = mock(StageActivity::class.java)
        val resolver = mock(ContentResolver::class.java)
        val uri = Uri.parse("content://storage/score")
        val stream = ByteArrayOutputStream()
        StageActivity.activeStageActivity = WeakReference(activity)
        `when`(activity.contentResolver).thenReturn(resolver)
        `when`(resolver.openOutputStream(uri, "wt")).thenReturn(stream)
        val variable = UserVariable("score", 3.0)
        val writer = WriteVariableToFileAction().apply {
            formula = Formula("score")
            userVariable = variable
        }
        assertFalse(writer.act(0f))
        variable.value = 4.0

        writer.onIntentResult(7, Activity.RESULT_OK, Intent().setData(uri))

        assertEquals("3", stream.toString("UTF-8"))
        assertTrue(writer.act(0f))
    }

    @Test
    @Config(sdk = [31])
    fun failedSafReadDoesNotDeleteSource() {
        StageActivity.messageHandler = Handler(Looper.getMainLooper())
        val activity = mock(StageActivity::class.java)
        val resolver = mock(ContentResolver::class.java)
        val uri = Uri.parse("content://storage/score")
        StageActivity.activeStageActivity = WeakReference(activity)
        `when`(activity.contentResolver).thenReturn(resolver)
        `when`(activity.context).thenReturn(activity)
        `when`(resolver.openInputStream(uri)).thenThrow(FileNotFoundException("unreadable"))
        val variable = UserVariable("score", 9.0)
        val reader = ReadVariableFromFileAction().apply {
            formula = Formula("score")
            userVariable = variable
            deleteFile = true
        }
        assertFalse(reader.act(0f))

        reader.onIntentResult(7, Activity.RESULT_OK, Intent().setData(uri))

        assertEquals(9.0, variable.value)
        verify(resolver, never()).delete(any(Uri::class.java), any(), any())
        assertTrue(reader.act(0f))
    }
}
