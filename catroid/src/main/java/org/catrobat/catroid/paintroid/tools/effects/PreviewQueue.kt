package org.catrobat.catroid.paintroid.tools.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import kotlin.math.sqrt

internal const val PREVIEW_PIXELS = 262_144
private const val INLINE_PIXELS = 16_384

internal data class PreviewKey<T>(val source: Bitmap, val area: Rect, val command: T) {
    val generation = source.generationId
    val pixels = area.width().toLong() * area.height()
    val scale = sqrt(PREVIEW_PIXELS.toDouble() / pixels).coerceAtMost(1.0).toFloat()
    val width = (area.width() * scale).toInt().coerceIn(1, PREVIEW_PIXELS)
    val height = (area.height() * scale).toInt().coerceIn(1, PREVIEW_PIXELS / width)

    fun sameSource(other: PreviewKey<T>) = source === other.source && generation == other.generation && area == other.area
}

internal class FilterFrame {
    var layer: Bitmap? = null
    var overlay: Bitmap? = null
    val area = Rect()
    private var original: Bitmap? = null
    private var generation = 0

    fun bind(source: Bitmap, bounds: Rect, generation: Int = source.generationId) {
        original = source
        this.generation = generation
        area.set(bounds)
    }

    fun matches(source: Bitmap) = original === source && !source.isRecycled && generation == source.generationId

    fun fits(source: Bitmap, bounds: Rect): Boolean = matches(source) && area == bounds &&
        (layer != null || overlay != null) && layer.fitsArea() && overlay.fitsArea()

    private fun Bitmap?.fitsArea() = this == null || !isRecycled && width == area.width() && height == area.height()

    fun release() {
        layer?.recycle()
        overlay?.recycle()
        layer = null
        overlay = null
        original = null
    }
}

internal fun Bitmap?.buffer(width: Int, height: Int): Bitmap {
    if (this != null && !isRecycled && this.width == width && this.height == height) return this
    this?.recycle()
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
}

internal class PreviewInput(private val lock: Any) {
    private val copy = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
    private var bitmap: Bitmap? = null
    private var original = WeakReference<Bitmap>(null)
    private var generation = 0
    private val region = Rect()

    fun read(key: PreviewKey<*>): Bitmap? {
        val cached = bitmap
        if (cached != null && original.get() === key.source && generation == key.generation && region == key.area) return cached
        val next = cached.buffer(key.width, key.height)
        bitmap = next
        generation = 0
        synchronized(lock) {
            if (key.source.isRecycled || key.source.generationId != key.generation) return null
            Canvas(next).drawBitmap(key.source, key.area, Rect(0, 0, key.width, key.height), copy)
        }
        generation = key.generation
        original = WeakReference(key.source)
        region.set(key.area)
        return next
    }
}

internal class PreviewQueue<T>(
    private val invalidate: (() -> Unit)?,
    private val render: (PreviewKey<T>, FilterFrame, () -> Boolean) -> Boolean
) {
    private val scope = CoroutineScope(Dispatchers.Default)
    @Volatile private var latest: PreviewKey<T>? = null
    private var published: PreviewKey<T>? = null
    private var front = FilterFrame()
    private var back = FilterFrame()
    private var running = false
    @Volatile private var epoch = 0

    fun request(key: PreviewKey<T>, adjusting: Boolean = false) {
        synchronized(this) {
            val last = latest
            if (last != null && last.sameSource(key) && last.command == key.command) return
            latest = key
            if (running) return
            running = true
        }
        val inlineLimit = if (adjusting) INLINE_PIXELS / 4 else INLINE_PIXELS
        if (invalidate == null || key.pixels <= inlineLimit) drain(false) else scope.launch { drain(true) }
    }

    private fun drain(async: Boolean) {
        while (true) {
            val startEpoch: Int
            val key = synchronized(this) {
                startEpoch = epoch
                latest ?: run {
                    running = false
                    back.release()
                    return
                }
            }
            val complete = try {
                render(key, back) { startEpoch != epoch || latest?.sameSource(key) != true }
            } catch (error: RuntimeException) {
                Log.e("PaintroidPreview", "Preview render failed", error)
                false
            } catch (error: OutOfMemoryError) {
                back.release()
                Log.w("PaintroidPreview", "Preview buffer unavailable", error)
                false
            }
            val publish: Boolean
            val finished = synchronized(this) {
                val next = latest
                publish = complete && startEpoch == epoch && next?.sameSource(key) == true
                if (publish) {
                    back.bind(key.source, key.area, key.generation)
                    val old = front
                    front = back
                    back = old
                    published = key
                }
                val done = next == null || next === key || publish && next.command == key.command
                if (done) {
                    running = false
                    if (!publish) latest = null
                    if (next == null) back.release()
                }
                done
            }
            if (publish && async) invalidate?.invoke()
            if (finished) return
        }
    }

    @Synchronized fun draw(block: (FilterFrame) -> Unit): Boolean {
        val key = latest ?: return false
        if (published?.sameSource(key) != true || !front.matches(key.source)) return false
        block(front)
        return true
    }

    @Synchronized fun take(source: Bitmap, command: T, bounds: Rect): FilterFrame? {
        val key = published ?: return null
        if (key.command != command || key.scale != 1f || !front.fits(source, bounds)) return null
        epoch++
        published = null
        latest = null
        return front.also { front = FilterFrame() }
    }

    @Synchronized fun clear() {
        epoch++
        latest = null
        published = null
        front.release()
        if (!running) back.release()
    }
}
