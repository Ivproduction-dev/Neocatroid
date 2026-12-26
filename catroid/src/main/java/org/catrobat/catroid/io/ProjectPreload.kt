package org.catrobat.catroid.io

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.catrobat.catroid.common.LookData
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Sprite
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap

class ProjectPreload private constructor(
    sprites: Iterable<Sprite>,
    includeSounds: Boolean,
    private val maxBytes: Long
) {
    private val looks = ArrayList<LookData>()
    private val sounds = ArrayList<File>()
    @Volatile private var completed = 0

    @JvmOverloads
    constructor(project: Project, maxBytes: Long = DEFAULT_MAX_BYTES) : this(
        project.sceneList.flatMap { scene ->
            scene.physicsWorld
            scene.spriteList
        }, true, maxBytes
    )

    init {
        // Collect references on the stage thread. A sprite may already own a live or backed-up Look.
        val seen = Collections.newSetFromMap(IdentityHashMap<LookData, Boolean>())
        for (sprite in sprites) {
            for (look in sprite.lookList) {
                if (seen.add(look)) looks.add(look)
            }
            if (includeSounds) {
                for (sound in sprite.soundList) sound.file?.let(sounds::add)
            }
        }
    }

    val progress: Float get() = completed.toFloat() / maxOf(looks.size + sounds.size, 1)

    private val job = CoroutineScope(Dispatchers.IO).launch(start = CoroutineStart.LAZY) {
        var remaining = maxBytes
        for (look in looks) {
            ensureActive()
            try {
                if (remaining > 0L) synchronized(look) {
                    ensureActive()
                    remaining -= look.preloadPixmap(remaining)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("ProjectPreload", "Cannot preload look ${look.name}", error)
            }
            completed++
        }
        for (file in sounds) {
            ensureActive()
            file.exists()
            completed++
        }
    }

    fun start(): Job {
        job.start()
        return job
    }

    fun cancel() = job.cancel()

    companion object {
        private val DEFAULT_MAX_BYTES = minOf(64L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8)

        @JvmStatic
        fun forSprites(sprites: List<Sprite>) = ProjectPreload(sprites, false, DEFAULT_MAX_BYTES)
    }
}
