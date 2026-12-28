package org.catrobat.catroid.content

import android.util.Log
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.PerspectiveCamera
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.utils.ScreenUtils
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.particles.ParticleManager
import org.catrobat.catroid.raptor.ThreeDManager
import org.catrobat.catroid.raptor.postprocessing.ShaderUniforms
import org.catrobat.catroid.stage.ShowTextActor
import org.catrobat.catroid.stage.StageActivity

class RenderTexture(val width: Int, val height: Int) {
    var fbo: FrameBuffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, true)
    var camera2D = OrthographicCamera(width.toFloat(), height.toFloat())
    var camera3D = PerspectiveCamera(67f, width.toFloat(), height.toFloat())
    var textureRegion: TextureRegion

    val spritesToRender = mutableListOf<Sprite>()
    val actorsToRender = mutableListOf<Actor>()

    var autoUpdate: Boolean = true
    var needsUpdate: Boolean = true

    var render2D: Boolean = true
    var render3D: Boolean = false

    var shader: ShaderProgram? = null
    val customUniforms = mutableMapOf<String, Any>()
    var useMipmaps: Boolean = false

    var use3DPostProcessing: Boolean = false
    var uniforms: ShaderUniforms? = null
    var pipelineOwner: ThreeDManager? = null

    fun releasePipeline() {
        pipelineOwner?.removeBufferPipeline(fbo)
        pipelineOwner = null
    }

    init {
        textureRegion = TextureRegion(fbo.colorBufferTexture).apply { flip(false, true) }
        camera3D.near = 0.1f
        camera3D.far = 2500f
    }

    fun dispose() {
        releasePipeline()
        fbo.dispose()
        shader?.dispose()
        uniforms = null
        spritesToRender.clear()
        actorsToRender.clear()
        customUniforms.clear()
    }
}

object RenderTextureManager {
    val renderTextures = mutableMapOf<String, RenderTexture>()

    var isRenderingToBuffer: Boolean = false
        private set

    var isMain2DRenderEnabled: Boolean = true
    var isMainFast2DRenderEnabled: Boolean = true
    var isMain3DRenderEnabled: Boolean = true

    private const val GLOBAL_ROTATION_FIX = 90f
    private val tempMatrix = Matrix4()

    private var tempFbo: FrameBuffer? = null
    private val shaderCamera = OrthographicCamera()

    private var totalTime: Float = 0f

    private var generation = 0
    private var renderThread: Thread? = null

    fun createRenderTarget(name: String, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val existing = renderTextures[name]
        if (existing != null && existing.width == width && existing.height == height) return
        val requested = generation
        val create = Runnable {
            if (requested != generation) return@Runnable
            val newTarget = try {
                RenderTexture(width, height)
            } catch (failure: RuntimeException) {
                Log.e("RenderTextureManager", "Cannot create buffer $name ($width x $height)", failure)
                return@Runnable
            }
            renderTextures.put(name, newTarget)?.dispose()
        }
        if (Thread.currentThread() === renderThread && !isRenderingToBuffer) create.run() else Gdx.app.postRunnable(create)
    }

    @JvmStatic
    fun addVariableTextToTarget(bufferName: String, variableName: String) {
        val target = renderTextures[bufferName] ?: return
        val stageListener = StageActivity.getActiveStageListener() ?: return
        val actors = stageListener.stage?.actors ?: return

        for (i in 0 until actors.size) {
            val actor = actors.get(i)
            if (actor is ShowTextActor) {
                if (actor.variableNameToCompare.equals(variableName.trim(), ignoreCase = true)) {
                    if (!target.actorsToRender.contains(actor)) {
                        target.actorsToRender.add(actor)
                    }
                    break
                }
            }
        }
    }

    @JvmStatic
    fun setTextBufferOnly(variableName: String, onlyInBuffer: Boolean) {
        val stageListener = StageActivity.getActiveStageListener() ?: return
        val actors = stageListener.stage?.actors ?: return
        val trimmedName = variableName.trim()

        for (i in 0 until actors.size) {
            val actor = actors.get(i)
            if (actor is ShowTextActor) {
                if (actor.variableNameToCompare.equals(trimmedName, ignoreCase = true)) {
                    actor.isVisible = !onlyInBuffer
                    break
                }
            }
        }
    }

    @JvmStatic
    fun removeVariableTextFromTarget(bufferName: String, variableName: String) {
        val target = renderTextures[bufferName] ?: return
        val iterator = target.actorsToRender.iterator()
        while (iterator.hasNext()) {
            val actor = iterator.next()
            if (actor is ShowTextActor) {
                if (actor.variableNameToCompare.equals(variableName.trim(), ignoreCase = true)) {
                    iterator.remove()
                    break
                }
            }
        }
    }

    fun addSpriteToTarget(name: String, sprite: Sprite) {
        val target = renderTextures[name] ?: return
        if (!target.spritesToRender.contains(sprite)) {
            target.spritesToRender.add(sprite)
        }
    }

    fun removeSpriteFromTarget(name: String, sprite: Sprite) {
        renderTextures[name]?.spritesToRender?.remove(sprite)
    }

    fun setBufferMode(name: String, r2d: Boolean, r3d: Boolean) {
        renderTextures[name]?.let {
            it.render2D = r2d
            it.render3D = r3d
            if (!r3d) it.releasePipeline()
        }
    }

    fun setBufferMipmapping(name: String, enabled: Boolean) {
        val target = renderTextures[name] ?: return
        target.useMipmaps = enabled
        if (!enabled) target.fbo.colorBufferTexture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
    }

    fun setBufferShader(name: String, vertexCode: String?, fragmentCode: String?) {
        val target = renderTextures[name] ?: return
        Gdx.app.postRunnable {
            if (renderTextures[name] !== target) return@postRunnable
            target.shader?.dispose()
            target.uniforms = null
            if (vertexCode.isNullOrEmpty() || fragmentCode.isNullOrEmpty()) {
                target.shader = null
            } else {
                val program = ShaderProgram(vertexCode, fragmentCode)
                if (program.isCompiled) {
                    target.shader = program
                    target.uniforms = ShaderUniforms(program)
                } else {
                    Log.e("RenderTextureManager", "Ошибка шейдера буфера: ${program.log}")
                    program.dispose()
                    target.shader = null
                }
            }
        }
    }

    @JvmStatic
    fun setBufferShaderUniform(bufferName: String, name: String, value: Any) {
        val target = renderTextures[bufferName] ?: return
        target.customUniforms[if (name.startsWith("u_")) name else "u_$name"] = value
    }

    fun setBufferPostProcessing(name: String, enabled: Boolean) {
        val target = renderTextures[name] ?: return
        target.use3DPostProcessing = enabled
        if (!enabled) target.releasePipeline()
    }

    fun setTargetCamera2D(name: String, x: Float, y: Float, zoom: Float, rotation: Float) {
        renderTextures[name]?.camera2D?.let {
            it.position.set(x, y, 0f)
            it.zoom = zoom
            it.up.set(0f, 1f, 0f)
            it.direction.set(0f, 0f, -1f)
            it.rotate(rotation + GLOBAL_ROTATION_FIX)
            it.update()
        }
    }

    fun setTargetCamera3D(name: String, x: Float, y: Float, z: Float, yaw: Float, pitch: Float, roll: Float, fov: Float) {
        renderTextures[name]?.camera3D?.let {
            it.position.set(x, y, z)
            it.fieldOfView = fov

            val rotation = com.badlogic.gdx.math.Quaternion().setEulerAngles(yaw, pitch, roll)
            it.direction.set(0f, 0f, -1f)
            rotation.transform(it.direction)
            it.up.set(0f, 1f, 0f)
            rotation.transform(it.up)

            it.update()
        }
    }

    fun setAutoUpdate(name: String, auto: Boolean) {
        renderTextures[name]?.autoUpdate = auto
    }

    fun saveBufferToFile(name: String, fileName: String) {
        Gdx.app.postRunnable {
            val target = renderTextures[name] ?: return@postRunnable

            target.fbo.begin()
            val pixels = try {
                ScreenUtils.getFrameBufferPixels(0, 0, target.width, target.height, true)
            } finally {
                target.fbo.end()
            }

            Thread {
                val pixmap = Pixmap(target.width, target.height, Pixmap.Format.RGBA8888)
                val buffer = pixmap.pixels
                buffer.clear()
                buffer.put(pixels)
                buffer.position(0)

                val projectDir = ProjectManager.getInstance().currentProject.filesDir.absolutePath
                val file = Gdx.files.absolute("$projectDir/$fileName")

                PixmapIO.writePNG(file, pixmap)
                pixmap.dispose()
                Log.d("RenderTextureManager", "Сохранен скриншот буфера: ${file.path()}")
            }.start()
        }
    }

    fun getTextureRegion(name: String): TextureRegion? = renderTextures[name]?.textureRegion
    fun getWidth(name: String): Int = renderTextures[name]?.width ?: 0
    fun getHeight(name: String): Int = renderTextures[name]?.height ?: 0

    fun renderAllTargets(batch: Batch) {
        renderThread = Thread.currentThread()
        if (renderTextures.isEmpty()) return
        val wasDrawing = batch.isDrawing
        val oldShader = batch.shader
        val oldColor = batch.packedColor
        tempMatrix.set(batch.projectionMatrix)
        totalTime += Gdx.graphics.deltaTime
        isRenderingToBuffer = true
        try {
            if (wasDrawing) batch.end()
            for ((name, target) in renderTextures) {
                if (!target.autoUpdate && !target.needsUpdate) continue
                try {
                    var depth: Texture? = null
                    if (target.render3D) {
                        val manager = StageActivity.getActiveStageListener()?.threeDManager
                        if (target.pipelineOwner !== manager) target.releasePipeline()
                        val depthRequested = target.shader?.hasUniform("u_depthTexture") == true
                        target.pipelineOwner = if (target.use3DPostProcessing || depthRequested) manager else null
                        depth = manager?.renderSceneForCustomCamera(target.camera3D, target.fbo, target.use3DPostProcessing, depthRequested)
                    }
                    if (target.render2D) draw2D(name, target, batch)
                    if (target.shader != null) applyShaderPostProcessing(target, batch, depth)
                    if (target.useMipmaps) {
                        target.fbo.colorBufferTexture.bind(0)
                        Gdx.gl.glGenerateMipmap(GL20.GL_TEXTURE_2D)
                        target.fbo.colorBufferTexture.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear)
                    }
                    target.needsUpdate = false
                } catch (failure: RuntimeException) {
                    Log.e("RenderTextureManager", "Buffer render failed: $name", failure)
                } finally {
                    batch.shader = oldShader
                    batch.packedColor = oldColor
                }
            }
        } finally {
            isRenderingToBuffer = false
            batch.projectionMatrix = tempMatrix
            if (wasDrawing && !batch.isDrawing) batch.begin()
        }
    }

    private fun draw2D(name: String, target: RenderTexture, batch: Batch) {
        target.fbo.begin()
        try {
            if (!target.render3D) {
                Gdx.gl.glClearColor(0f, 0f, 0f, 0f)
                Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT or GL20.GL_DEPTH_BUFFER_BIT)
            }
            Gdx.gl.glDisable(GL20.GL_DEPTH_TEST)
            Gdx.gl.glDisable(GL20.GL_CULL_FACE)
            target.camera2D.update()
            batch.projectionMatrix = target.camera2D.combined
            batch.begin()
            for (sprite in target.spritesToRender) sprite.look?.draw(batch, 1f)
            for (actor in target.actorsToRender) actor.draw(batch, 1f)
            ParticleManager.getInstance().renderForBuffer(name, batch)
        } finally {
            endPass(target.fbo, batch)
        }
    }

    private fun applyShaderPostProcessing(target: RenderTexture, batch: Batch, depth: Texture?) {
        val shader = target.shader ?: return
        val uniforms = target.uniforms ?: return
        val temp = tempFbo?.takeIf { it.width == target.width && it.height == target.height } ?: run {
            tempFbo?.dispose()
            tempFbo = null
            FrameBuffer(Pixmap.Format.RGBA8888, target.width, target.height, false).also { tempFbo = it }
        }
        val width = target.width.toFloat()
        val height = target.height.toFloat()
        shaderCamera.setToOrtho(false, width, height)
        batch.projectionMatrix = shaderCamera.combined
        val blend = batch.isBlendingEnabled
        batch.disableBlending()
        batch.color = Color.WHITE
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST)
        Gdx.gl.glDisable(GL20.GL_CULL_FACE)
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0)
        try {
            temp.begin()
            try {
                Gdx.gl.glClearColor(0f, 0f, 0f, 0f)
                Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
                batch.shader = shader
                batch.begin()
                shader.setUniformf(uniforms.location("u_time"), totalTime)
                shader.setUniformf(uniforms.location("u_resolution"), width, height)
                if (depth != null) {
                    depth.bind(1)
                    Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0)
                    shader.setUniformi(uniforms.location("u_depthTexture"), 1)
                    shader.setUniformf(uniforms.location("u_cameraNear"), target.camera3D.near)
                    shader.setUniformf(uniforms.location("u_cameraFar"), target.camera3D.far)
                }
                uniforms.apply(target.customUniforms)
                batch.draw(target.fbo.colorBufferTexture, 0f, 0f, width, height, 0, 0, target.width, target.height, false, true)
            } finally {
                endPass(temp, batch)
            }
            target.fbo.begin()
            try {
                batch.shader = null
                batch.begin()
                batch.draw(temp.colorBufferTexture, 0f, 0f, width, height, 0, 0, target.width, target.height, false, true)
            } finally {
                endPass(target.fbo, batch)
            }
        } finally {
            if (blend) batch.enableBlending()
        }
    }

    private fun endPass(fbo: FrameBuffer, batch: Batch) {
        try {
            if (batch.isDrawing) batch.end()
        } finally {
            fbo.end()
        }
    }

    fun clearAll() {
        generation++
        renderThread = null
        renderTextures.values.forEach { it.dispose() }
        renderTextures.clear()
        tempFbo?.dispose()
        tempFbo = null
        totalTime = 0f
        isMain2DRenderEnabled = true
        isMainFast2DRenderEnabled = true
        isMain3DRenderEnabled = true
    }
}
