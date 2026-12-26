package org.catrobat.catroid.particles;

import android.util.Log;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.ParticleEffect;
import com.badlogic.gdx.graphics.g2d.Sprite;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.PixmapTextureData;
import com.badlogic.gdx.utils.Array;
import com.google.gson.Gson;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.stage.StageActivity;
import org.catrobat.catroid.stage.StageListener;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public class ParticleManager {
    private static final String TAG = "ParticleManager";
    private static final Pattern FILE_NAME_NOISE = Pattern.compile("[\"'\r\n\t]");
    private static ParticleManager instance;

    private final Map<String, ParticleEffectModel> effectTemplates = new ConcurrentHashMap<>();
    private final Map<String, ParticleInstance> activeInstances = new ConcurrentHashMap<>();
    private final Map<String, ParticleActor> activeActors = new ConcurrentHashMap<>();

    private final Map<String, TextureRegion> textureRegionCache = new HashMap<>();
    private final ParticleInstance.ParticlePool particlePool = new ParticleInstance.ParticlePool();

    private final Gson gson = new Gson();

    private ParticleEffect lookEffectTemplate;
    private Pixmap defaultPixmap;
    private TextureRegion defaultTextureRegion;

    private ParticleManager() {}

    public static synchronized ParticleManager getInstance() {
        if (instance == null) {
            instance = new ParticleManager();
        }
        return instance;
    }

    public synchronized ParticleEffect createLookEffect() {
        if (lookEffectTemplate == null) {
            ParticleEffect template = new ParticleEffect();
            template.load(Gdx.files.internal("particles"), Gdx.files.internal(""));
            lookEffectTemplate = template;
        }
        // libGDX copies the emitter but only shallow-copies its array of mutable sprites.
        ParticleEffect effect = new ParticleEffect(lookEffectTemplate);
        for (int i = 0; i < effect.getEmitters().size; i++) {
            Array<Sprite> sprites = effect.getEmitters().get(i).getSprites();
            for (int j = 0; j < sprites.size; j++) {
                sprites.set(j, new Sprite(sprites.get(j)));
            }
        }
        return effect;
    }

    public synchronized void validateGLContext() {
        if (Gdx.gl == null || defaultTextureRegion != null) return;

        try {
            defaultPixmap = new Pixmap(16, 16, Pixmap.Format.RGBA8888);
            defaultPixmap.setColor(Color.WHITE);
            defaultPixmap.fillCircle(8, 8, 7);
            // Keep the pixels for libGDX to re-upload on GL context loss.
            Texture texture = new Texture(new PixmapTextureData(defaultPixmap, null, false, false, true));
            defaultTextureRegion = new TextureRegion(texture);
        } catch (Exception e) {
            if (defaultPixmap != null) {
                defaultPixmap.dispose();
                defaultPixmap = null;
            }
            Log.e(TAG, "Error creating default particle texture", e);
            return;
        }
        for (ParticleInstance particle : activeInstances.values()) {
            particle.setTextureRegion(resolveTextureRegion(particle.model));
        }
    }

    public void registerEffectTemplate(String effectId, ParticleEffectModel model) {
        if (effectId == null || model == null) return;
        String cleanId = effectId.trim().replace("'", "").replace("\"", "");
        effectTemplates.put(cleanId, model);
    }

    public void spawnInstance(String effectFile, String instanceId, float x, float y) {
        String cleanFileName = effectFile.trim().replace("'", "").replace("\"", "");
        String cleanInstanceId = instanceId.trim().replace("'", "").replace("\"", "");

        ParticleEffectModel model = effectTemplates.get(cleanFileName);

        if (model == null) {
            model = loadModelFromProjectFile(cleanFileName);
            if (model != null) {
                effectTemplates.put(cleanFileName, model);
            }
        }

        if (model == null) {
            model = new ParticleEffectModel();
            model.effectId = cleanFileName;
            effectTemplates.put(cleanFileName, model);
        }

        ParticleEffectModel instanceModel = model.clone();
        TextureRegion region = getTextureRegionForModel(instanceModel);

        ParticleInstance particleInstance = new ParticleInstance(cleanInstanceId, instanceModel, region, particlePool);
        particleInstance.x = x;
        particleInstance.y = y;

        ParticleInstance previous = activeInstances.put(cleanInstanceId, particleInstance);
        if (previous != null) {
            previous.stop(true);
            removeActor(cleanInstanceId);
        }

        Gdx.app.postRunnable(() -> {
            if (activeInstances.get(cleanInstanceId) != particleInstance) return;
            ParticleActor actor = new ParticleActor(particleInstance);
            activeActors.put(cleanInstanceId, actor);

            StageListener stageListener = StageActivity.getActiveStageListener();
            if (stageListener != null && stageListener.getStage() != null) {
                stageListener.getStage().addActor(actor);
            }
        });
    }


    public void setZIndex(String instanceId, int zIndex) {
        if (instanceId == null) return;
        String cleanId = instanceId.trim().replace("'", "").replace("\"", "");
        ParticleActor actor = activeActors.get(cleanId);
        if (actor != null) {
            Gdx.app.postRunnable(() -> {
                StageListener stageListener = StageActivity.getActiveStageListener();
                if (stageListener != null) {
                    stageListener.setActorZIndexSafely(actor, zIndex);
                } else {
                    actor.setZIndex(zIndex);
                }
            });
        }
    }

    public void bringToFront(String instanceId) {
        if (instanceId == null) return;
        String cleanId = instanceId.trim().replace("'", "").replace("\"", "");
        ParticleActor actor = activeActors.get(cleanId);
        if (actor != null) {
            Gdx.app.postRunnable(actor::toFront);
        }
    }

    public void sendToBack(String instanceId) {
        if (instanceId == null) return;
        String cleanId = instanceId.trim().replace("'", "").replace("\"", "");
        ParticleActor actor = activeActors.get(cleanId);
        if (actor != null) {
            Gdx.app.postRunnable(actor::toBack);
        }
    }

    public synchronized TextureRegion getTextureRegionForModel(ParticleEffectModel model) {
        validateGLContext();
        return resolveTextureRegion(model);
    }

    private TextureRegion resolveTextureRegion(ParticleEffectModel model) {
        if (model == null || model.textureFileName == null || model.textureFileName.isEmpty()) {
            return defaultTextureRegion;
        }
        String cleanName = FILE_NAME_NOISE.matcher(model.textureFileName).replaceAll("").trim();
        if (cleanName.isEmpty()) return defaultTextureRegion;

        TextureRegion cached = textureRegionCache.get(cleanName);
        if (cached != null) return cached;
        if (Gdx.gl == null) return defaultTextureRegion;

        try {
            Project project = ProjectManager.getInstance().getCurrentProject();
            if (project != null) {
                File file = project.getFile(cleanName);
                if (file != null && file.exists() && file.length() > 0) {
                    Texture texture = new Texture(Gdx.files.absolute(file.getAbsolutePath()));
                    TextureRegion region = new TextureRegion(texture);

                    textureRegionCache.put(cleanName, region);

                    return region;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Texture creating error: " + cleanName, e);
        }

        return defaultTextureRegion;
    }

    public ParticleEffectModel loadModelFromProjectFile(String fileName) {
        try {
            Project project = ProjectManager.getInstance().getCurrentProject();
            if (project == null) return null;

            String cleanName = FILE_NAME_NOISE.matcher(fileName).replaceAll("").trim();
            File filesDir = project.getFilesDir();
            File targetFile = project.getFile(cleanName);

            if (!targetFile.exists()) {
                File[] allFiles = filesDir.listFiles();
                if (allFiles != null) {
                    for (File f : allFiles) {
                        if (f.isFile() && f.getName().trim().equalsIgnoreCase(cleanName)) {
                            targetFile = f;
                            break;
                        }
                    }
                }
            }

            if (!targetFile.exists() || targetFile.length() == 0) return null;

            String json = com.google.common.io.Files.toString(targetFile, StandardCharsets.UTF_8);
            return gson.fromJson(json, ParticleEffectModel.class);
        } catch (Exception e) {
            Log.e(TAG, "Error reading file: " + fileName, e);
        }
        return null;
    }

    public ParticleInstance getInstance(String instanceId) {
        if (instanceId == null) return null;
        String cleanId = instanceId.trim().replace("'", "").replace("\"", "");
        return activeInstances.get(cleanId);
    }

    public void updateAll(float delta) {
        if (activeInstances.isEmpty()) return;
        validateGLContext();
        for (ParticleInstance pInstance : activeInstances.values()) {
            pInstance.update(delta);
        }
    }

    public void renderForBuffer(String bufferName, Batch batch) {
        if (bufferName == null || bufferName.trim().isEmpty()) return;
        String cleanBufferName = bufferName.trim();

        for (ParticleInstance pInstance : activeInstances.values()) {
            String targetBuffer = pInstance.targetBufferName;
            if (targetBuffer != null && targetBuffer.trim().equalsIgnoreCase(cleanBufferName)) {
                if (pInstance.bufferMode != ParticleInstance.BufferRenderMode.SCREEN_ONLY) {
                    pInstance.draw(batch);
                }
            }
        }
    }

    public void stopInstance(String instanceId, boolean immediate) {
        if (instanceId == null) return;
        String cleanId = instanceId.trim().replace("'", "").replace("\"", "");
        ParticleInstance pInstance = activeInstances.get(cleanId);
        if (pInstance != null) {
            pInstance.stop(immediate);
            if (immediate) {
                activeInstances.remove(cleanId);
                removeActor(cleanId);
            }
        }
    }

    private void removeActor(String id) {
        ParticleActor actor = activeActors.remove(id);
        if (actor != null) {
            Gdx.app.postRunnable(actor::remove);
        }
    }

    public synchronized void resetForNewScene() {
        for (ParticleInstance particle : activeInstances.values()) {
            particle.stop(true);
        }
        for (ParticleActor actor : activeActors.values()) {
            actor.remove();
        }
        activeActors.clear();
        activeInstances.clear();
        effectTemplates.clear();
        for (TextureRegion region : textureRegionCache.values()) {
            region.getTexture().dispose();
        }
        textureRegionCache.clear();
    }

    public void clearAll() {
        resetForNewScene();
    }

    public synchronized void dispose() {
        clearAll();
        particlePool.clear();
        if (defaultTextureRegion != null) {
            defaultTextureRegion.getTexture().dispose();
            defaultTextureRegion = null;
            defaultPixmap.dispose();
            defaultPixmap = null;
        }
        if (lookEffectTemplate != null) {
            lookEffectTemplate.dispose();
            lookEffectTemplate = null;
        }
    }
}
