package org.catrobat.catroid.test.ui

import org.catrobat.catroid.io.asynctask.ImportCancellation
import org.catrobat.catroid.io.ZipArchiver
import org.catrobat.catroid.ui.animation.EditorMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.InterruptedIOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EditorMotionTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun feedbackOnlyUsesTheRemainderOfTheMinimum() {
        val motion = EditorMotion.EXPRESSIVE
        assertEquals(300L, motion.remaining(started = 100L, now = 220L))
        assertEquals(0L, motion.remaining(started = 100L, now = 520L))
        assertEquals(0L, motion.remaining(started = 100L, now = 3000L))
        assertEquals(0L, motion.remaining(100L, motion.splashMs, 2000L))
    }

    @Test
    fun fastActionsDoNotWaitInQuickOrDisabledModes() {
        assertEquals(0L, EditorMotion.OFF.duration(240))
        assertEquals(0L, EditorMotion.OFF.splashMs)
        assertEquals(0L, EditorMotion.OFF.remaining(started = 0, now = 0))
        assertEquals(0L, EditorMotion.QUICK.remaining(started = 0, now = 0))
        assertTrue(EditorMotion.QUICK.duration(240) < EditorMotion.EXPRESSIVE.duration(240))
        assertTrue(EditorMotion.FULL.feedbackMs > EditorMotion.EXPRESSIVE.feedbackMs)
    }

    @Test
    fun cancelledImportCannotStartInstalling() {
        val cancellation = ImportCancellation()
        assertTrue(cancellation.request())
        assertTrue(cancellation.cancelled)
        assertFalse(cancellation.beginInstall())
    }

    @Test
    fun installationCannotBeInterruptedOrReportedAsCancelled() {
        val cancellation = ImportCancellation()
        assertTrue(cancellation.beginInstall())
        assertFalse(cancellation.request())
        assertFalse(cancellation.cancelled)
    }

    @Test
    fun cancellationStopsInsideALargeZipEntry() {
        val archive = folder.newFile("project.zip")
        val dest = folder.newFolder("unzipped")
        val data = ByteArray(512 * 1024).also { java.util.Random(10L).nextBytes(it) }
        ZipOutputStream(archive.outputStream()).use {
            it.putNextEntry(ZipEntry("resource.bin"))
            it.write(data)
        }
        val partial = File(dest, "resource.bin")
        val cancellation = ImportCancellation()
        val listener = object : ZipArchiver.UnzipProgressListener {
            override fun onProgress(percent: Int, filesDone: Int, totalFiles: Int, currentFile: String) {
                error("The current entry should not have finished")
            }

            override fun checkCancelled() {
                if (partial.length() > 0) cancellation.request()
                cancellation.checkCancelled()
            }
        }
        try {
            ZipArchiver().unzip(archive, dest, listener)
            error("Cancellation did not interrupt unzip")
        } catch (_: InterruptedIOException) {
            assertTrue(partial.length() in 1L until data.size.toLong())
        }
    }
}
