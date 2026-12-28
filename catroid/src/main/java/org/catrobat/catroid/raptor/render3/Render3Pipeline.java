package org.catrobat.catroid.raptor.render3;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Disposable;

import net.mgsx.gltf.scene3d.scene.SceneManager;

import org.catrobat.catroid.raptor.ThreeDManager;
import org.catrobat.catroid.raptor.lod.LODMeshGroup;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class Render3Pipeline implements Disposable {

    private final ThreeDManager engine;

    private final UniversalProbeVolume probeVolume = new UniversalProbeVolume();
    private CinematicBloom cinematicBloom;

    private final Map<String, LODMeshGroup> lodGroups = new HashMap<>();
    private final LODMeshGroup.Cache lodCache = new LODMeshGroup.Cache();
    private final Map<String, BoundingBox> rawBounds = new HashMap<>();
    private final Vector3 tmpPos = new Vector3();
    private final Vector3 tmpScale = new Vector3();

    private final float[] ssaoKernel = new float[16 * 3];

    private FrameBuffer hdrBaseFbo;
    private FrameBuffer indirectHalfFbo;

    private ShaderProgram indirectShader;
    private ShaderProgram uberShader;

    private SpriteBatch screenBatch;
    private OrthographicCamera screenCam;

    private boolean isInitialized = false;

    public float exposure = 1.0f;
    public float bloomIntensity = 0.7f;

    public float aoRadius = 1.0f;
    public float aoIntensity = 0.5f;
    public float aoBias = 0.02f;

    public float giRadius = 3.5f;
    public float giIntensity = 0.02f;

    public float ssrReflectivity = 0.5f;

    public Render3Pipeline(ThreeDManager engine) {
        this.engine = engine;
        generateKernel();
    }

    private void generateKernel() {
        for (int i = 0; i < 16; i++) {
            Vector3 v = new Vector3(MathUtils.random() * 2 - 1, MathUtils.random() * 2 - 1, MathUtils.random()).nor();
            float scale = (float) i / 16f;
            scale = MathUtils.lerp(0.1f, 1.0f, scale * scale);
            v.scl(scale);
            ssaoKernel[i * 3] = v.x;
            ssaoKernel[i * 3 + 1] = v.y;
            ssaoKernel[i * 3 + 2] = v.z;
        }
    }

    public void init(int width, int height) {
        if (isInitialized) disposeBuffers();
        try {
            allocateBuffers(width, height);
            isInitialized = true;
        } catch (RuntimeException | OutOfMemoryError failure) {
            disposeBuffers();
            throw failure;
        }
    }

    private void allocateBuffers(int width, int height) {
        int w = Math.max(2, width);
        int h = Math.max(2, height);

        screenBatch = new SpriteBatch();
        screenBatch.disableBlending();
        screenCam = new OrthographicCamera();
        screenCam.setToOrtho(false, 1, 1);

        cinematicBloom = new CinematicBloom();
        cinematicBloom.resize(w, h);

        hdrBaseFbo = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, true);
        hdrBaseFbo.getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);

        indirectHalfFbo = new FrameBuffer(Pixmap.Format.RGBA8888, Math.max(2, w / 2), Math.max(2, h / 2), false);
        indirectHalfFbo.getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);

        loadShaders();
    }

    public void resize(int width, int height) {
        init(width, height);
    }

    private void loadShaders() {
        String vsh = "attribute vec4 a_position;\n" +
                "attribute vec4 a_color;\n" +
                "attribute vec2 a_texCoord0;\n" +
                "uniform mat4 u_projTrans;\n" +
                "varying vec2 v_texCoords;\n" +
                "void main() {\n" +
                "    v_texCoords = a_texCoord0;\n" +
                "    gl_Position = u_projTrans * a_position;\n" +
                "}";

        indirectShader = new ShaderProgram(vsh, Gdx.files.internal("shaders/render3_indirect_halfres.frag").readString().replace("u_colorTexture", "u_texture"));
        uberShader = new ShaderProgram(vsh, Gdx.files.internal("shaders/render3_uber.frag").readString().replace("u_sceneTexture", "u_texture"));

        if (!indirectShader.isCompiled()) Gdx.app.error("Render3", "Indirect Shader Error:\n" + indirectShader.getLog());
        if (!uberShader.isCompiled()) Gdx.app.error("Render3", "Uber Shader Error:\n" + uberShader.getLog());
    }

    public void registerObject(String id, ModelInstance inst) {
        if (inst == null || rawBounds.containsKey(id)) return;
        BoundingBox box = engine.getObjectBounds(id);
        if (box == null) return;
        rawBounds.put(id, box);
        LODMeshGroup group = null;
        try {
            group = new LODMeshGroup(inst, lodCache);
            lodGroups.put(id, group);
        } catch (RuntimeException | LinkageError | OutOfMemoryError failure) {
            if (group != null) {
                lodGroups.remove(id);
                group.dispose();
            }
            Gdx.app.error("Render3", "Using original geometry for " + id, failure);
        }
    }

    public void unregisterObject(String id, ModelInstance inst) {
        rawBounds.remove(id);
        LODMeshGroup group = lodGroups.remove(id);
        if (group != null) {
            group.restoreOriginalMeshes(inst);
            group.dispose();
        }
    }

    public void restoreAllOriginalMeshes(Map<String, ModelInstance> sceneObjects) {
        for (Map.Entry<String, LODMeshGroup> entry : lodGroups.entrySet()) {
            entry.getValue().restoreOriginalMeshes(sceneObjects.get(entry.getKey()));
            entry.getValue().dispose();
        }
        lodGroups.clear();
        rawBounds.clear();
    }

    public void prepare(Camera camera, SceneManager sceneManager, Map<String, ModelInstance> sceneObjects,
                        Set<String> inactiveObjects) {
        updateLODs(camera, sceneObjects, inactiveObjects);
        probeVolume.updateBake(sceneObjects, rawBounds, sceneManager, engine.skyColor, engine.getSunLightDirection(),
                engine.getSunLightColor(), engine.getSunLightIntensity());
    }

    public void render(Camera camera, FrameBuffer depthFbo, FrameBuffer materialFbo, FrameBuffer output) {
        if (!isInitialized) init(output.getWidth(), output.getHeight());
        hdrBaseFbo.begin();
        try {
            Gdx.gl.glClearColor(engine.skyColor.r, engine.skyColor.g, engine.skyColor.b, engine.skyColor.a);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
            engine.renderColorsOnly(hdrBaseFbo.getWidth(), hdrBaseFbo.getHeight());
        } finally {
            hdrBaseFbo.end();
        }
        Texture baseTex = hdrBaseFbo.getColorBufferTexture();
        screenBatch.setProjectionMatrix(screenCam.combined);
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDisable(GL20.GL_CULL_FACE);
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        if (!indirectShader.isCompiled() || !uberShader.isCompiled() || !cinematicBloom.isReady()) {
            output.begin();
            try {
                screenBatch.setShader(null);
                screenBatch.begin();
                draw(baseTex);
            } finally {
                finishPass(output);
            }
            return;
        }
        indirectHalfFbo.begin();
        try {
            screenBatch.setShader(indirectShader);
            screenBatch.begin();
            depthFbo.getColorBufferTexture().bind(1);
            materialFbo.getColorBufferTexture().bind(2);
            Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
            indirectShader.setUniformi("u_depthTexture", 1);
            indirectShader.setUniformi("u_materialTexture", 2);
            indirectShader.setUniformMatrix("u_projectionMatrix", camera.projection);
            indirectShader.setUniformMatrix("u_viewMatrix", camera.view);
            indirectShader.setUniformf("u_farPlane", camera.far);
            indirectShader.setUniform3fv("u_kernel[0]", ssaoKernel, 0, ssaoKernel.length);
            indirectShader.setUniformf("u_aoRadius", aoRadius);
            indirectShader.setUniformf("u_aoIntensity", aoIntensity);
            indirectShader.setUniformf("u_aoBias", aoBias);
            indirectShader.setUniformf("u_giIntensity", giIntensity);
            indirectShader.setUniformf("u_giRadius", giRadius);
            indirectShader.setUniformf("u_reflectivityMulti", ssrReflectivity);
            indirectShader.setUniformf("u_thickness", 0.5f);
            indirectShader.setUniformf("u_maxDistance", 50.0f);
            indirectShader.setUniformf("u_stride", 0.35f);
            indirectShader.setUniformi("u_maxSteps", 30);
            draw(baseTex);
        } finally {
            finishPass(indirectHalfFbo);
        }
        Texture bloomTex = cinematicBloom.process(baseTex);
        output.begin();
        try {
            screenBatch.setShader(uberShader);
            screenBatch.begin();
            bloomTex.bind(1);
            indirectHalfFbo.getColorBufferTexture().bind(2);
            Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
            uberShader.setUniformi("u_bloomTexture", 1);
            uberShader.setUniformi("u_indirectTexture", 2);
            uberShader.setUniformf("u_bloomIntensity", bloomIntensity);
            uberShader.setUniformf("u_exposure", exposure);
            draw(baseTex);
        } finally {
            finishPass(output);
        }
    }

    private void draw(Texture texture) {
        screenBatch.draw(texture, 0, 0, 1, 1, 0, 0, texture.getWidth(), texture.getHeight(), false, true);
    }

    private void finishPass(FrameBuffer fbo) {
        try {
            Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
            if (screenBatch.isDrawing()) screenBatch.end();
        } finally {
            fbo.end();
        }
    }

    private void updateLODs(Camera camera, Map<String, ModelInstance> sceneObjects, Set<String> inactiveObjects) {
        for (Map.Entry<String, ModelInstance> entry : sceneObjects.entrySet()) {
            String id = entry.getKey();
            if (inactiveObjects.contains(id)) continue;

            ModelInstance inst = entry.getValue();
            BoundingBox localBox = rawBounds.get(id);
            if (localBox == null) {
                registerObject(id, inst);
                localBox = rawBounds.get(id);
                if (localBox == null) continue;
            }

            LODMeshGroup lg = lodGroups.get(id);
            if (lg != null) {
                inst.transform.getTranslation(tmpPos);
                inst.transform.getScale(tmpScale);

                float maxScale = Math.max(Math.abs(tmpScale.x), Math.max(Math.abs(tmpScale.y), Math.abs(tmpScale.z)));
                float localRadius = Math.max(localBox.getWidth(), Math.max(localBox.getHeight(), localBox.getDepth())) * 0.5f;
                float worldRadius = localRadius * maxScale;

                float dist = camera.position.dst(tmpPos);
                if (dist > 0.001f) {
                    float coverage = (worldRadius * 2.0f) / dist;
                    lg.update(inst, coverage);
                }
            }
        }
    }

    private void disposeBuffers() {
        if (hdrBaseFbo != null) hdrBaseFbo.dispose();
        if (indirectHalfFbo != null) indirectHalfFbo.dispose();
        if (cinematicBloom != null) cinematicBloom.dispose();
        if (indirectShader != null) indirectShader.dispose();
        if (uberShader != null) uberShader.dispose();
        if (screenBatch != null) screenBatch.dispose();
        hdrBaseFbo = null;
        indirectHalfFbo = null;
        cinematicBloom = null;
        indirectShader = null;
        uberShader = null;
        screenBatch = null;
        isInitialized = false;
    }

    @Override
    public void dispose() {
        if (isInitialized) disposeBuffers();
        for (LODMeshGroup group : lodGroups.values()) group.dispose();
        lodGroups.clear();
        rawBounds.clear();
    }
}
