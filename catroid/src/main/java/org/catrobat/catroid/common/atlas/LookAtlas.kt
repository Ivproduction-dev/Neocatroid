package org.catrobat.catroid.common.atlas

import android.util.Log
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureRegion
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.common.LookData
import org.catrobat.catroid.common.TilemapLookData
import org.catrobat.catroid.content.Scene
import java.nio.IntBuffer
import java.util.Collections
import java.util.IdentityHashMap

object LookAtlas {

    private const val TAG = "LookAtlas"
    private const val MIN_PAGE_SIZE = 1024
    private const val MAX_PAGE_SIZE = 4096
    private const val PADDING = 2
    private const val MAX_LOOK_PIXELS = 1024L * 1024L
    private const val MAX_PACKED_PIXELS = 4L * 1024L * 1024L

    private class Placement(val texture: Texture, val slot: AtlasSlot)

    @JvmStatic
    var enabled: Boolean = true

    @Volatile
    private var disabled = false

    @Volatile
    private var dirty = true

    private var built = false
    private var builtFrame = -1L
    private var frozen = false

    private val registered = ArrayList<LookData>()
    private val registeredSet: MutableSet<LookData> = Collections.newSetFromMap(IdentityHashMap())
    private val regions: IdentityHashMap<LookData, TextureRegion> = IdentityHashMap()
    private val packed: MutableSet<LookData> = Collections.newSetFromMap(IdentityHashMap())
    private val pages = ArrayList<Texture>()
    private val retired = ArrayList<Texture>()
    private val retiredOlder = ArrayList<Texture>()

    @JvmStatic
    fun invalidate() {
        dirty = true
    }

    @JvmStatic
    fun onSceneStart() {
        frozen = false
        dirty = true
    }

    @JvmStatic
    fun invalidateLook(lookData: LookData) {
        packed.remove(lookData)
        regions.remove(lookData)
        dirty = true
    }

    @JvmStatic
    fun regionFor(lookData: LookData?): TextureRegion? {
        if (lookData == null || !enabled || disabled) {
            return null
        }
        if (lookData is TilemapLookData) {
            return null
        }
        if (dirty && !frozen) {
            rebuild()
        }
        if (!built || !packed.contains(lookData)) {
            return null
        }
        return regions[lookData]
    }

    @JvmStatic
    fun ownsTexture(texture: Texture?): Boolean {
        if (texture == null) {
            return false
        }
        return pages.contains(texture) || retired.contains(texture)
                || retiredOlder.contains(texture)
    }

    @JvmStatic
    fun dispose() {
        dirty = true
        frozen = false
        built = false
        builtFrame = -1L
        packed.clear()
        registered.clear()
        registeredSet.clear()
        regions.clear()
        for (texture in pages) {
            texture.dispose()
        }
        pages.clear()
        for (texture in retired) {
            texture.dispose()
        }
        retired.clear()
        for (texture in retiredOlder) {
            texture.dispose()
        }
        retiredOlder.clear()
    }

    private fun rebuild() {
        val graphics = Gdx.graphics
        if (graphics == null || Gdx.gl == null) {
            return
        }
        if (graphics.frameId == builtFrame) {
            return
        }
        dirty = false
        try {
            build(graphics.frameId)
        } catch (t: Throwable) {
            fail(t)
        }
    }

    private fun fail(t: Throwable) {
        disabled = true
        built = false
        dirty = false
        Log.w(TAG, "look atlas disabled", t)
        packed.clear()
        retired.addAll(pages)
        pages.clear()
    }

    private fun build(frame: Long) {
        builtFrame = frame
        val pageSize = maxTextureSize()
        collectLooks()
        regions.keys.retainAll(registeredSet)

        val lookByKey = HashMap<String, LookData>()
        val itemsByFormat = LinkedHashMap<Pixmap.Format, MutableList<AtlasItem>>()
        var budget = MAX_PACKED_PIXELS
        for (look in registered) {
            if (budget == 0L) break
            if (look.isAtlasExcluded() || !look.fitsAtlas(minOf(budget, MAX_LOOK_PIXELS))) {
                continue
            }
            val pixmap = pixmapOf(look) ?: continue
            val format = pixmap.getFormat()
            if (format != Pixmap.Format.RGBA8888 && format != Pixmap.Format.RGB888) {
                continue
            }
            val width = pixmap.getWidth()
            val height = pixmap.getHeight()
            val area = width.toLong() * height.toLong()
            if (area <= 0L || area > MAX_LOOK_PIXELS || area > budget) {
                continue
            }
            budget -= area
            val key = format.name + ":" + lookKey(look)
            itemsByFormat.getOrPut(format) { ArrayList() }.add(AtlasItem(key, width, height))
            lookByKey[key] = look
        }

        val packer = AtlasPacker(maxPageSize = pageSize, padding = PADDING)
        val placements = IdentityHashMap<LookData, Placement>()
        val newPages = ArrayList<Texture>()
        try {
            for ((format, items) in itemsByFormat) {
                val result = packer.pack(items)
                for (page in result.pages) {
                    buildPage(page, format, lookByKey, placements, newPages)
                }
            }
        } catch (t: Throwable) {
            for (texture in newPages) {
                texture.dispose()
            }
            throw t
        }

        for (texture in retiredOlder) {
            texture.dispose()
        }
        retiredOlder.clear()
        retiredOlder.addAll(retired)
        retired.clear()
        retired.addAll(pages)
        pages.clear()
        pages.addAll(newPages)

        packed.clear()
        packed.addAll(placements.keys)
        for ((look, placement) in placements) {
            var region = regions[look]
            if (region == null) {
                region = TextureRegion()
                regions[look] = region
            }
            applyRegion(region, placement.texture, placement.slot)
        }
        built = true
        frozen = true
    }

    private fun buildPage(
        page: AtlasPage,
        format: Pixmap.Format,
        lookByKey: Map<String, LookData>,
        placements: IdentityHashMap<LookData, Placement>,
        newPages: MutableList<Texture>
    ) {
        var width = 0
        var height = 0
        for (slot in page.slots.values) {
            val right = slot.x + slot.width
            val bottom = slot.y + slot.height
            if (right > width) {
                width = right
            }
            if (bottom > height) {
                height = bottom
            }
        }
        if (width <= 0 || height <= 0) {
            return
        }
        val pixmap = Pixmap(width, height, format)

        val placedLooks = ArrayList<LookData>()
        val placedSlots = ArrayList<AtlasSlot>()
        try {
            pixmap.setBlending(Pixmap.Blending.None)
            for ((key, slot) in page.slots) {
                val look = lookByKey[key] ?: continue
                val source = pixmapOf(look) ?: continue
                try {
                    pixmap.drawPixmap(source, 0, 0, source.getWidth(), source.getHeight(),
                            slot.x, slot.y, slot.width, slot.height)
                    placedLooks.add(look)
                    placedSlots.add(slot)
                } catch (t: Throwable) {
                    Log.w(TAG, "look not packed: " + look.getName(), t)
                }
            }
            if (placedLooks.isEmpty()) {
                return
            }
            val texture = Texture(pixmap)
            texture.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest)
            newPages.add(texture)
            for (index in placedLooks.indices) {
                placements[placedLooks[index]] = Placement(texture, placedSlots[index])
            }
        } finally {
            pixmap.dispose()
        }
    }

    private fun applyRegion(region: TextureRegion, texture: Texture, slot: AtlasSlot) {
        val flipX = region.isFlipX
        val flipY = region.isFlipY
        region.setTexture(texture)
        region.setRegion(slot.x, slot.y, slot.width, slot.height)
        if (flipX || flipY) {
            region.flip(flipX, flipY)
        }
    }

    private fun collectLooks() {
        registered.clear()
        registeredSet.clear()
        try {
            val project = ProjectManager.getInstance()?.currentProject ?: return
            for (scene in project.getSceneList()) {
                addScene(scene)
            }
            if (project.hasGlobalScene()) {
                val globalScene = project.getGlobalScene()
                if (globalScene != null) {
                    addScene(globalScene)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "look collection failed", t)
        }
    }

    private fun addScene(scene: Scene) {
        for (sprite in scene.getSpriteList()) {
            for (look in sprite.getLookList()) {
                val lookData = look ?: continue
                if (lookData is TilemapLookData) {
                    continue
                }
                if (registeredSet.add(lookData)) {
                    registered.add(lookData)
                }
            }
        }
    }

    private fun pixmapOf(look: LookData): Pixmap? = try {
        look.getPixmap()
    } catch (t: Throwable) {
        Log.w(TAG, "look pixmap unavailable: " + look.getName(), t)
        null
    }

    private fun lookKey(look: LookData): String {
        val id = look.getLookId()
        return (if (id == null) "" else id) + "#" + Integer.toHexString(System.identityHashCode(look))
    }

    private fun maxTextureSize(): Int {
        val size = try {
            val buffer = IntBuffer.allocate(1)
            Gdx.gl.glGetIntegerv(GL20.GL_MAX_TEXTURE_SIZE, buffer)
            buffer.get(0)
        } catch (t: Throwable) {
            MIN_PAGE_SIZE
        }
        return when {
            size < MIN_PAGE_SIZE -> MIN_PAGE_SIZE
            size > MAX_PAGE_SIZE -> MAX_PAGE_SIZE
            else -> size
        }
    }
}
