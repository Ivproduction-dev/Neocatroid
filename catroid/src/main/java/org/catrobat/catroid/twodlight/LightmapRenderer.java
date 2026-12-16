package org.catrobat.catroid.twodlight;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.ScreenUtils;
import org.catrobat.catroid.content.Look;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.physics.IPhysicsWorld;
import org.catrobat.catroid.physics.PhysicsWorld;

import java.util.ArrayList;
import java.util.List;

public class LightmapRenderer {

    private static final float LIGHTMAP_SCALE = 0.25f;
    private static final String TAG = "Lightmap2D";

    private static final String PRECISION_PREAMBLE =
            "#ifdef GL_ES\n"
                    + "precision mediump float;\n"
                    + "#define VPRECISION mediump\n"
                    + "#else\n"
                    + "#define VPRECISION\n"
                    + "#endif\n";

    private static final String MULTIPLY_VERTEX =
            PRECISION_PREAMBLE
                    + "attribute vec4 a_position;\n"
                    + "attribute vec4 a_color;\n"
                    + "attribute vec2 a_texCoord0;\n"
                    + "uniform mat4 u_projTrans;\n"
                    + "varying VPRECISION vec4 v_color;\n"
                    + "varying VPRECISION vec2 v_texCoords;\n"
                    + "void main() {\n"
                    + "   v_color = a_color;\n"
                    + "   v_texCoords = a_texCoord0;\n"
                    + "   gl_Position = u_projTrans * a_position;\n"
                    + "}\n";
    private static final String MULTIPLY_FRAGMENT =
            PRECISION_PREAMBLE
                    + "varying VPRECISION vec4 v_color;\n"
                    + "varying VPRECISION vec2 v_texCoords;\n"
                    + "uniform sampler2D u_texture;\n"
                    + "void main() {\n"
                    + "   vec3 light = texture2D(u_texture, v_texCoords).rgb;\n"
                    + "   gl_FragColor = vec4(light, 1.0);\n"
                    + "}\n";

    private FrameBuffer lightFbo;
    private com.badlogic.gdx.graphics.g2d.TextureRegion lightRegion;
    private SpriteBatch multiplyBatch;
    private ShapeRenderer shapes;
    private ShaderProgram multiplyShader;
    private final OrthographicCamera lightCam = new OrthographicCamera();
    private final ShadowCaster shadowCaster = new ShadowCaster();
    private final ShadowProxyBodies shadowProxies = new ShadowProxyBodies();
    private final Color centerColor = new Color();
    private final Color edgeColor = new Color();
    private int fboWidth;
    private int fboHeight;
    private boolean shaderLogged;
    private boolean diagLogged;

    private IPhysicsWorld raycastWorld;
    private final LightRaycaster physicsRaycaster = new LightRaycaster() {
        @Override
        public float castRay(float startX, float startY, float endX, float endY,
                java.util.Set<String> ignoredSpriteNames, float[] outHitPoint) {
            return raycastWorld.castLightRay(startX, startY, endX, endY, ignoredSpriteNames, outHitPoint);
        }
    };
    private float[] fanRingX = new float[0];
    private float[] fanRingY = new float[0];
    private final List<ShadowProxyBodies.SpriteInfo> proxyInfos = new ArrayList<>();
    private final List<PooledSpriteInfo> proxyInfoPool = new ArrayList<>();

    private static final class PooledSpriteInfo implements ShadowProxyBodies.SpriteInfo {
        Sprite spriteRef;
        Look lookRef;
        boolean bodyFlag;

        @Override
        public Sprite sprite() {
            return spriteRef;
        }

        @Override
        public String name() {
            return spriteRef.getName();
        }

        @Override
        public float centerX() {
            return lookRef.getX() + lookRef.getWidth() / 2f;
        }

        @Override
        public float centerY() {
            return lookRef.getY() + lookRef.getHeight() / 2f;
        }

        @Override
        public float halfWidth() {
            return lookRef.getWidth() / 2f;
        }

        @Override
        public float halfHeight() {
            return lookRef.getHeight() / 2f;
        }

        @Override
        public float angleDegrees() {
            return lookRef.getRotation();
        }

        @Override
        public boolean isVisible() {
            return lookRef.isVisible();
        }

        @Override
        public boolean isBackground() {
            return false;
        }

        @Override
        public boolean hasRealBody() {
            return bodyFlag;
        }
    }

    public void render(LightManager2D manager, OrthographicCamera camera, IPhysicsWorld physicsWorld) {
        if (manager == null || camera == null) {
            return;
        }
        List<Light2D> active = manager.getActiveLights();
        if (active.isEmpty()) {
            return;
        }
        if (!manager.getShadowLights().isEmpty() && physicsWorld != null) {
            syncProxies(physicsWorld);
        }
        try {
            ensureResources(camera);
            if (lightFbo == null) {
                return;
            }
            renderLightmap(manager, active, camera, physicsWorld);
            multiplyOntoScene(camera);
            if (!diagLogged) {
                diagLogged = true;
                Gdx.app.log(TAG, "multiply pass: fbo=" + fboWidth + "x" + fboHeight
                        + " shader=" + (multiplyShader != null && multiplyShader.isCompiled())
                        + " active=" + active.size());
            }
        } catch (Throwable throwable) {
            Gdx.app.error(TAG, "Light render failed, skipping pass", throwable);
            recoverGlResources();
        }
    }

    private void recoverGlResources() {
        disposeFbo();
        if (shapes != null) {
            try {
                shapes.dispose();
            } catch (Exception ignored) {
            }
            shapes = null;
        }
        if (multiplyBatch != null) {
            try {
                multiplyBatch.dispose();
            } catch (Exception ignored) {
            }
            multiplyBatch = null;
        }
        if (multiplyShader != null) {
            try {
                multiplyShader.dispose();
            } catch (Exception ignored) {
            }
            multiplyShader = null;
            shaderLogged = false;
        }
        try {
            restoreDefaultBlend();
        } catch (Throwable ignored) {
        }
    }

    private void ensureResources(OrthographicCamera camera) {
        int width = Math.max(1, (int) Math.ceil(camera.viewportWidth * LIGHTMAP_SCALE));
        int height = Math.max(1, (int) Math.ceil(camera.viewportHeight * LIGHTMAP_SCALE));
        if (lightFbo == null || width != fboWidth || height != fboHeight) {
            disposeFbo();
            lightFbo = new FrameBuffer(com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888,
                    width, height, false);
            lightFbo.getColorBufferTexture().setFilter(Texture.TextureFilter.Linear,
                    Texture.TextureFilter.Linear);
            lightRegion = new com.badlogic.gdx.graphics.g2d.TextureRegion(
                    lightFbo.getColorBufferTexture());
            lightRegion.flip(false, true);
            fboWidth = width;
            fboHeight = height;
        }
        if (multiplyBatch == null) {
            multiplyBatch = new SpriteBatch();
        }
        if (shapes == null) {
            shapes = new ShapeRenderer();
            shapes.setAutoShapeType(true);
        }
        if (multiplyShader == null) {
            boolean oldPedantic = ShaderProgram.pedantic;
            ShaderProgram.pedantic = false;
            try {
                multiplyShader = new ShaderProgram(MULTIPLY_VERTEX, MULTIPLY_FRAGMENT);
            } finally {
                ShaderProgram.pedantic = oldPedantic;
            }
            if (!multiplyShader.isCompiled() && !shaderLogged) {
                shaderLogged = true;
                Gdx.app.error(TAG, "Multiply shader failed: " + multiplyShader.getLog());
            }
        }
        lightCam.viewportWidth = camera.viewportWidth;
        lightCam.viewportHeight = camera.viewportHeight;
        lightCam.position.set(camera.position);
        lightCam.update();
    }

    private void renderLightmap(LightManager2D manager, List<Light2D> active,
            OrthographicCamera camera, IPhysicsWorld physicsWorld) {
        float ambient = manager.getAmbient();
        lightFbo.begin();
        try {
            ScreenUtils.clear(ambient, ambient, ambient, 1f);
            LightRaycaster raycaster = null;
            if (physicsWorld != null) {
                raycastWorld = physicsWorld;
                raycaster = physicsRaycaster;
            }

            Gdx.gl.glEnable(GL20.GL_BLEND);
            Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
            shapes.setProjectionMatrix(lightCam.combined);
            shapes.begin(ShapeRenderer.ShapeType.Filled);
            try {
                ensureFanArrays(ShadowCaster.DEFAULT_RAY_COUNT);
                for (Light2D light : active) {
                    LightRaycaster lightRays = (light.isShadowsEnabled() && raycaster != null)
                            ? raycaster : null;
                    ShadowCaster.ShadowFan fan = shadowCaster.computeFan(light, lightRays,
                            manager.getNoShadowSprites(), ShadowCaster.DEFAULT_RAY_COUNT, fanRingX, fanRingY);
                    drawFan(light, fan);
                }
            } finally {
                try {
                    shapes.end();
                } catch (Throwable ignored) {
                }
            }
        } finally {
            try {
                lightFbo.end();
            } catch (Throwable ignored) {
            }
            try {
                restoreDefaultBlend();
            } catch (Throwable ignored) {
            }
        }
    }

    private void ensureFanArrays(int rayCount) {
        int needed = rayCount + 1;
        if (fanRingX.length < needed) {
            fanRingX = new float[needed];
            fanRingY = new float[needed];
        }
    }

    private void drawFan(Light2D light, ShadowCaster.ShadowFan fan) {
        float clamped = Math.max(0f, Math.min(1f, light.getIntensity()));
        float multiplier = light.getLightType() == Light2D.TYPE_ASTRA ? 2.5f : 1.5f;
        float gain = Math.min(1f, clamped * multiplier);
        float r = Math.min(1f, light.getRed() * gain);
        float g = Math.min(1f, light.getGreen() * gain);
        float b = Math.min(1f, light.getBlue() * gain);
        centerColor.set(r, g, b, clamped);
        edgeColor.set(r, g, b, 0f);
        float cx = light.getX();
        float cy = light.getY();
        for (int i = 0; i < fan.rayCount; i++) {
            shapes.triangle(cx, cy, fan.ringX[i], fan.ringY[i], fan.ringX[i + 1], fan.ringY[i + 1],
                    centerColor, edgeColor, edgeColor);
        }
    }

    private void multiplyOntoScene(OrthographicCamera camera) {
        if (multiplyShader == null || !multiplyShader.isCompiled()) {
            return;
        }
        float halfW = camera.viewportWidth / 2f;
        float halfH = camera.viewportHeight / 2f;
        float left = camera.position.x - halfW;
        float bottom = camera.position.y - halfH;
        multiplyBatch.setProjectionMatrix(camera.combined);
        multiplyBatch.setShader(multiplyShader);
        multiplyBatch.setBlendFunction(GL20.GL_DST_COLOR, GL20.GL_ZERO);
        multiplyBatch.begin();
        try {
            multiplyBatch.draw(lightRegion, left, bottom, camera.viewportWidth,
                    camera.viewportHeight);
        } finally {
            try {
                multiplyBatch.end();
            } catch (Throwable ignored) {
            }
            try {
                multiplyBatch.setShader(null);
            } catch (Throwable ignored) {
            }
            try {
                restoreDefaultBlend();
            } catch (Throwable ignored) {
            }
        }
    }

    private void restoreDefaultBlend() {
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    void syncProxies(IPhysicsWorld physicsWorld, List<Sprite> sprites, Sprite backgroundSprite) {
        if (physicsWorld == null || sprites == null) {
            return;
        }
        com.badlogic.gdx.physics.box2d.World world;
        try {
            Object nativeWorld = physicsWorld.getNativeWorld();
            if (!(nativeWorld instanceof com.badlogic.gdx.physics.box2d.World)) {
                return;
            }
            world = (com.badlogic.gdx.physics.box2d.World) nativeWorld;
        } catch (Exception e) {
            return;
        }
        if (world == null) {
            return;
        }
        proxyInfos.clear();
        int poolIndex = 0;
        for (Sprite sprite : sprites) {
            if (sprite == null || sprite.look == null || sprite == backgroundSprite) {
                continue;
            }
            final Sprite current = sprite;
            final Look look = sprite.look;
            final boolean hasBody;
            try {
                hasBody = physicsWorld.hasPhysicsObject(current);
            } catch (Exception e) {
                continue;
            }
            PooledSpriteInfo info;
            if (poolIndex < proxyInfoPool.size()) {
                info = proxyInfoPool.get(poolIndex);
            } else {
                info = new PooledSpriteInfo();
                proxyInfoPool.add(info);
            }
            poolIndex++;
            info.spriteRef = current;
            info.lookRef = look;
            info.bodyFlag = hasBody;
            proxyInfos.add(info);
        }
        try {
            shadowProxies.sync(world, proxyInfos);
        } catch (Throwable throwable) {
            Gdx.app.error(TAG, "Shadow proxy sync failed", throwable);
        }
    }

    private void syncProxies(IPhysicsWorld physicsWorld) {
        try {
            org.catrobat.catroid.stage.StageActivity stageActivity =
                    org.catrobat.catroid.stage.StageActivity.activeStageActivity != null
                            ? org.catrobat.catroid.stage.StageActivity.activeStageActivity.get()
                            : null;
            if (stageActivity == null || stageActivity.stageListener == null) {
                return;
            }
            List<Sprite> stageSprites = stageActivity.stageListener.getSpritesForLightProxies();
            Sprite background = null;
            try {
                org.catrobat.catroid.content.Scene scene = org.catrobat.catroid.ProjectManager
                        .getInstance().getCurrentlyPlayingScene();
                if (scene != null) {
                    background = scene.getBackgroundSprite();
                }
            } catch (Exception e) {
                background = null;
            }
            syncProxies(physicsWorld, stageSprites, background);
        } catch (Throwable throwable) {
            Gdx.app.error(TAG, "Shadow proxy lookup failed", throwable);
        }
    }

    public void dropProxies() {
        try {
            shadowProxies.dropAll();
        } catch (Exception e) {
            Gdx.app.error(TAG, "Shadow proxy drop failed", e);
        }
    }

    private void disposeFbo() {
        if (lightFbo != null) {
            try {
                lightFbo.dispose();
            } catch (Exception e) {
                Gdx.app.error(TAG, "FBO dispose failed", e);
            }
            lightFbo = null;
            lightRegion = null;
            fboWidth = 0;
            fboHeight = 0;
        }
    }

    public void dispose() {
        disposeFbo();
        try {
            shadowProxies.destroyAll();
        } catch (Throwable e) {
            Gdx.app.error(TAG, "Shadow proxy dispose failed", e);
        }
        if (multiplyBatch != null) {
            try {
                multiplyBatch.dispose();
            } catch (Throwable e) {
                Gdx.app.error(TAG, "Batch dispose failed", e);
            }
            multiplyBatch = null;
        }
        if (shapes != null) {
            try {
                shapes.dispose();
            } catch (Throwable e) {
                Gdx.app.error(TAG, "Shapes dispose failed", e);
            }
            shapes = null;
        }
        if (multiplyShader != null) {
            try {
                multiplyShader.dispose();
            } catch (Throwable e) {
                Gdx.app.error(TAG, "Shader dispose failed", e);
            }
            multiplyShader = null;
        }
    }
}
