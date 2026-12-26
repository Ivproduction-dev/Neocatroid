package org.catrobat.catroid.test.io

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import org.catrobat.catroid.common.LookData
import org.catrobat.catroid.io.ThumbnailCache
import org.catrobat.catroid.utils.ImageEditing
import org.catrobat.catroid.utils.ImageEditing.ResizeType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProjectImagesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun invalidAndOverflowingDimensionsAreRejectedBeforePixelAllocation() {
        assertFalse(ImageEditing.canDecode(-1, 23))
        assertFalse(ImageEditing.canDecode(23, 0))
        assertFalse(ImageEditing.canDecode(65536, 65536))
        assertTrue(ImageEditing.canDecode(128, 256))
        val image = folder.newFile("small.png")
        save(image, 40, 20)
        val path = image.absolutePath
        assertNull(ImageEditing.getScaledBitmapFromPath(path, 0, 30, ResizeType.STRETCH_TO_RECTANGLE, false))
        assertNull(ImageEditing.getScaledBitmapFromPath(path, 65536, 65536, ResizeType.STRETCH_TO_RECTANGLE, false))
        assertNull(ImageEditing.decodeSampled(path, Int.MAX_VALUE, Int.MAX_VALUE, 2))
        assertEquals(40, requireNotNull(BitmapFactory.decodeFile(path)).width)
    }

    @Test
    fun resizingKeepsAspectRatioAndOriginalSizeWhenRequested() {
        val image = folder.newFile("rectangle.png")
        save(image, 60, 30)
        val path = image.absolutePath
        val fit = ImageEditing.getScaledBitmapFromPath(path, 100, 100, ResizeType.STAY_IN_RECTANGLE_WITH_SAME_ASPECT_RATIO, false)
        val fill = ImageEditing.getScaledBitmapFromPath(path, 10, 10, ResizeType.FILL_RECTANGLE_WITH_SAME_ASPECT_RATIO, true)
        val keep = ImageEditing.getScaledBitmapFromPath(path, 100, 100, ResizeType.STAY_IN_RECTANGLE_WITH_SAME_ASPECT_RATIO, true)
        assertEquals(100 to 50, fit.width to fit.height)
        assertEquals(20 to 10, fill.width to fill.height)
        assertEquals(60 to 30, keep.width to keep.height)
    }

    @Test
    fun thumbnailBudgetEvictsByAllocatedBytesAndNeverRecyclesDisplayedImages() {
        val small = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        val large = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailCache(large.allocationByteCount)
        assertSame(small, cache.load("small") { small })
        assertSame(small, cache.load("small") { error("decoded twice") })
        assertSame(large, cache.load("large") { large })
        assertNull(cache.get("small"))
        assertFalse(small.isRecycled)
        val oversized = Bitmap.createBitmap(30, 10, Bitmap.Config.ARGB_8888)
        assertSame(oversized, cache.load("tooBig") { oversized })
        assertNull(cache.get("tooBig"))
        assertSame(large, cache.get("large"))
        large.recycle()
        assertSame(small, cache.load("large") { small })
    }

    @Test
    fun looksShareThumbnailsUntilInvalidationOrFileReplacement() {
        val image = folder.newFile("look.png")
        save(image, 40, 20)
        val look = LookData("one", image)
        val thumbnail = look.thumbnailBitmap
        assertSame(thumbnail, LookData("two", image).thumbnailBitmap)
        assertEquals("image/png", look.imageMimeType)
        assertArrayEquals(intArrayOf(40, 20), look.measure)
        look.invalidateThumbnailBitmap()
        assertNotSame(thumbnail, look.thumbnailBitmap)
        val replacement = folder.newFile("replacement.png")
        save(replacement, 20, 40)
        look.file = replacement
        assertArrayEquals(intArrayOf(20, 40), look.measure)
        assertEquals(75, look.thumbnailBitmap.width)
        assertFalse(look.fitsAtlas(799L))
        assertEquals(0L, look.preloadPixmap(3199L))
    }

    private fun save(file: File, width: Int, height: Int) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
    }
}
