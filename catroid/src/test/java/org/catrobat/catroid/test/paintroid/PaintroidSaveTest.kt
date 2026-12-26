package org.catrobat.catroid.test.paintroid

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.core.content.FileProvider
import org.catrobat.catroid.paintroid.FileIO
import org.catrobat.catroid.paintroid.presenter.MainActivityPresenter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaintroidSaveTest {
    @get:Rule val folder = TemporaryFolder()
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun fileProviderWithoutDataColumnShowsNameWithoutMakingACopy() {
        val file = File(context.cacheDir, "набросок 1.png").apply { writeText("picture") }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileProvider", file)
        try {
            assertEquals(file.name, MainActivityPresenter.getPathFromUri(context, uri))
            assertFalse(File(context.cacheDir, "catroidTemp").exists())
        } finally {
            file.delete()
        }
    }

    @Test
    fun saveWritesTheRequestedImageAndReturnsTheOriginalUri() {
        val file = folder.newFile("drawing.png")
        val uri = Uri.fromFile(file)
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val cache = File(context.cacheDir, "images")
        val before = cache.list().orEmpty().toSet()

        assertEquals(uri, FileIO.saveBitmapToUri(uri, bitmap, context))
        assertEquals(Color.BLUE, BitmapFactory.decodeFile(file.path).getPixel(8, 8))
        assertEquals(before, cache.list().orEmpty().toSet())
    }
}
