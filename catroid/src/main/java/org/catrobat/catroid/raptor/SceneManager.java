package org.catrobat.catroid.raptor;

import android.util.Log;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.physics.bullet.dynamics.btRigidBody;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.GdxRuntimeException;
import com.badlogic.gdx.utils.Json;
import com.badlogic.gdx.utils.JsonWriter;

import org.catrobat.catroid.ProjectManager;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;


public class SceneManager {

    private static volatile WeakReference<SceneManager> instance = new WeakReference<>(null);

    public static SceneManager getInstance() {
        SceneManager current = instance.get();
        return current == null || current.engine.isDisposed() ? null : current;
    }

    public final ThreeDManager engine;
    private final Map<String, GameObject> gameObjects = new ConcurrentHashMap<>();
    private static final long LOADING_BUDGET_NANOS = 1_000_000L;
    private final ArrayDeque<GameObject> loadingQueue = new ArrayDeque<>();
    private final AtomicInteger pendingSceneRequests = new AtomicInteger();
    private final Set<File> activePrefabFiles = new HashSet<>();
    private final Thread renderThread = Thread.currentThread();

    private boolean isEditorMode = false;

    private GameObject mainCameraObject = null;
    private GameObject sunOwner;

    private boolean shadowsDisabled;
    private float disabledShadowSize;
    private int disabledShadowResolution;
    private boolean disabledUseCSM;
    private float disabledCsmFactor;

    private final Vector3 tmpPos = new Vector3();
    private final Quaternion tmpRot = new Quaternion();
    private final Vector3 tmpScale = new Vector3();
    private final Matrix4 tmpMat1 = new Matrix4();
    private final Matrix4 tmpMat2 = new Matrix4();
    private final Matrix4 tmpMat3 = new Matrix4();

    public String skyboxPath;

    private static class BoneAttachment {
        String childId;
        String parentModelId;
        String boneName;

        Vector3 localPosOffset = new Vector3();

        public BoneAttachment(String child, String parent, String bone) {
            this.childId = child;
            this.parentModelId = parent;
            this.boneName = bone;
        }
    }

    private final List<BoneAttachment> activeAttachments = new ArrayList<>();



    public void attachObjectToBone(String childId, String parentId, String boneName, float offsetX, float offsetY, float offsetZ) {
        if (childId == null || parentId == null || boneName == null || childId.equals(parentId)) return;
        detachObject(childId);

        BoneAttachment attachment = new BoneAttachment(childId, parentId, boneName);
        attachment.localPosOffset.set(offsetX, offsetY, offsetZ);

        activeAttachments.add(attachment);
    }

    public void detachObject(String childId) {
        activeAttachments.removeIf(a -> a.childId.equals(childId));
        cameraAttachments.removeIf(a -> a.childId.equals(childId));
    }

    public void setEditorMode(boolean isEditor) {
        if (isEditorMode == isEditor) return;
        for (GameObject go : gameObjects.values()) {
            AudioComponent audio = go.getComponent(AudioComponent.class);
            if (audio != null && (audio.hasStarted || audio.isPreviewPlaying)) resetAudio(go);
        }
        this.isEditorMode = isEditor;
    }

    public void findAndSetMainCamera() {
        mainCameraObject = null;
        for (GameObject go : gameObjects.values()) {
            CameraComponent camComp = go.getComponent(CameraComponent.class);
            if (camComp != null && camComp.isMainCamera && !go.pendingRebuild && isObjectActiveInHierarchy(go)) {
                mainCameraObject = go;
                if (!isEditorMode) applyCameraComponentToEngine(go, camComp);
                return;
            }
        }
    }


    public SceneManager(ThreeDManager lowLevelEngine) {
        this.engine = lowLevelEngine;
        this.engine.setSceneManager(this);
        instance = new WeakReference<>(this);
    }

    public static Json newSceneJson() {
        Json json = new Json();
        json.setIgnoreUnknownFields(true);
        json.setUsePrototypes(false);
        json.setElementType(GameObject.class, "components", Component.class);

        json.addClassTag("ParticleSystem3D", ParticleSystem3DComponent.class);
        json.addClassTag("MinMaxCurve", ParticleSystem3DComponent.MinMaxCurve.class);
        json.addClassTag("MinMaxGradient", ParticleSystem3DComponent.MinMaxGradient.class);
        json.addClassTag("Burst", ParticleSystem3DComponent.Burst.class);
        json.addClassTag("EmissionModule", ParticleSystem3DComponent.EmissionModule.class);
        json.addClassTag("ShapeModule", ParticleSystem3DComponent.ShapeModule.class);
        json.addClassTag("CollisionPlane", ParticleSystem3DComponent.CollisionPlane.class);
        json.addClassTag("SubEmitterEntry", ParticleSystem3DComponent.SubEmitterEntry.class);
        json.addClassTag("AudioComponent", AudioComponent.class);
        return json;
    }

    private boolean setLocalPose(GameObject go, GameObject parent, Matrix4 world) {
        if (parent != null) {
            Matrix4 parentWorld = parent.transform.worldTransform;
            if (Math.abs(parentWorld.det()) < 0.000001f) return false;
            world = tmpMat3.set(parentWorld).inv().mul(world);
        }
        world.getTranslation(go.transform.position);
        world.getRotation(go.transform.rotation, true);
        return true;
    }

    private boolean readPhysicsPose(GameObject go) {
        TransformComponent transform = go.transform;
        if (isEditorMode || (!transform.blockPose && (transform.pendingApply || transform.localChanged()))) return false;
        btRigidBody body = engine.getPhysicsBody(go.id);
        if (body == null || body.isDisposed() || body.isStaticObject() || body.isKinematicObject()) {
            transform.sleepingBody = null;
            return false;
        }
        boolean sleeping = !body.isActive();
        if (sleeping && transform.sleepingBody == body && !transform.blockPose) return false;
        body.getWorldTransform(tmpMat2);
        if (!setLocalPose(go, findGameObject(go.parentId), tmpMat2)) return false;
        transform.sleepingBody = sleeping ? body : null;
        return true;
    }

    public void update(float delta) {
        if (engine.isDisposed() || !engine.isInitialized()) {
            return;
        }

        processLoadingQueue();
        updateLocalTransforms(delta);
        for (GameObject go : gameObjects.values()) {
            if (go.parentId == null) updateTransformRecursive(go, null, true);
        }

        if (!isEditorMode && mainCameraObject != null) applyCameraPose(mainCameraObject);
        if (!cameraAttachments.isEmpty()) {
            com.badlogic.gdx.graphics.Camera cam = engine.getCamera();
            if (cam != null) {
                Matrix4 camWorld = tmpMat1.set(cam.view).inv();
                for (CameraAttachment att : cameraAttachments) {
                    GameObject child = findGameObject(att.childId);
                    if (child != null && !child.pendingRebuild) {
                        applyAttachment(child, tmpMat2.set(camWorld).mul(att.localOffsetMat));
                    }
                }
            }
        }

        for (BoneAttachment att : activeAttachments) {
            GameObject child = findGameObject(att.childId);
            if (child == null || child.pendingRebuild) continue;

            ModelInstance parentModel = engine.getModelInstance(att.parentModelId);
            if (parentModel == null) continue;

            com.badlogic.gdx.graphics.g3d.model.Node bone = parentModel.getNode(att.boneName, true);
            if (bone != null) {
                applyAttachment(child, tmpMat2.set(parentModel.transform).mul(bone.globalTransform)
                        .translate(att.localPosOffset));
            }
        }

        if (!isEditorMode) updateAudioComponents(delta);
    }

    private void applyAttachment(GameObject child, Matrix4 world) {
        GameObject parent = findGameObject(child.parentId);
        if (setLocalPose(child, parent, world)) {
            updateTransformRecursive(child, parent, false);
            applyTransformToEngineRecursive(child);
        }
    }

    private void updateAudioComponents(float delta) {
        for (GameObject go : gameObjects.values()) {
            if (go.pendingRebuild) continue;
            AudioComponent audio = go.getComponent(AudioComponent.class);
            if (audio == null || audio.soundFileName == null || audio.soundFileName.isEmpty()) continue;
            if (audio.playOnAwake && !audio.hasStarted && isObjectActiveInHierarchy(go)) {
                audio.delayTimer += delta;
                if (audio.delayTimer >= audio.startDelay) {
                    playAudioComponentSound(go, audio);
                    audio.hasStarted = true;
                }
            }
        }
    }

    public void playAudioComponentSound(GameObject go, AudioComponent audio) {
        if (audio == null || !isCurrent(go) || !isObjectActiveInHierarchy(go)) return;
        String file = audio.soundFileName;
        if (file == null || file.isEmpty()) return;
        String assetId = (audio.isMusic ? "music:" : "sound:") + file;
        engine.prepareAudio(assetId, file, audio.isMusic);
        engine.playSoundAttached(go.id, assetId, go.id, audio.volume, audio.pitch, audio.loop,
                audio.is3D, audio.maxDistance);
        audio.isPreviewPlaying = isEditorMode;
    }

    public void stopAudioComponentSound(GameObject go) {
        if (go == null || engine.isDisposed()) return;
        AudioComponent audio = go.getComponent(AudioComponent.class);
        if (audio != null) audio.isPreviewPlaying = false;
        engine.stopAttachedSounds(go.id);
    }

    private void resetAudio(GameObject go) {
        AudioComponent audio = go.getComponent(AudioComponent.class);
        if (audio == null) return;
        stopAudioComponentSound(go);
        audio.hasStarted = false;
        audio.delayTimer = 0f;
    }

    private final Vector3 tmpKeyframePos = new Vector3();
    private final Quaternion tmpKeyframeRot = new Quaternion();
    private final Vector3 tmpKeyframeScale = new Vector3();

    private void updateLocalTransforms(float delta) {
        for (GameObject go : gameObjects.values()) {
            if (go.pendingRebuild) continue;
            KeyframeComponent anim = go.getComponent(KeyframeComponent.class);
            if (anim != null && anim.isPlaying && isObjectActiveInHierarchy(go)) {
                updateKeyframe(go, anim, delta);
            }
            go.transform.poseFromPhysics = readPhysicsPose(go);
        }
    }

    private void updateKeyframe(GameObject go, KeyframeComponent anim, float delta) {
        synchronized (anim.keyframes) {
            if (anim.keyframes.isEmpty()) return;
            anim.currentTime += delta;
            float duration = anim.getDuration();
            if (anim.currentTime > duration) {
                if (anim.looping && duration > 0.0001f) {
                    anim.currentTime %= duration;
                } else {
                    anim.isPlaying = false;
                    anim.currentTime = duration;
                }
            }
            KeyframeData startFrame = anim.keyframes.get(0);
            KeyframeData endFrame = null;
            for (int i = 0; i < anim.keyframes.size(); i++) {
                KeyframeData frame = anim.keyframes.get(i);
                if (frame.time <= anim.currentTime) {
                    startFrame = frame;
                } else {
                    endFrame = frame;
                    break;
                }
            }
            if (endFrame == null || startFrame == endFrame) {
                go.transform.position.set(startFrame.position);
                go.transform.rotation.set(startFrame.rotation);
                go.transform.scale.set(startFrame.scale);
                return;
            }


            float frameDuration = endFrame.time - startFrame.time;
            float timeIntoFrame = anim.currentTime - startFrame.time;
            float alpha = (frameDuration > 0.0001f) ? MathUtils.clamp(timeIntoFrame / frameDuration, 0f, 1f) : 1f;


            float easedAlpha = org.catrobat.catroid.content.EasingFunctions.calculate(
                    startFrame.easingToNext, alpha, 1.0f, 0.0f, 1.0f
            );


            tmpKeyframePos.set(startFrame.position).lerp(endFrame.position, easedAlpha);
            tmpKeyframeRot.set(startFrame.rotation).slerp(endFrame.rotation, easedAlpha);
            tmpKeyframeScale.set(startFrame.scale).lerp(endFrame.scale, easedAlpha);

            go.transform.position.set(tmpKeyframePos);
            go.transform.rotation.set(tmpKeyframeRot);
            go.transform.scale.set(tmpKeyframeScale);
        }
    }



    public void playKeyframeAnimation(String objectId) {
        GameObject go = findGameObject(objectId);
        if (go == null) return;
        KeyframeComponent anim = go.getComponent(KeyframeComponent.class);
        if (anim != null) {
            anim.isPlaying = true;
        }
    }

    public void stopKeyframeAnimation(String objectId) {
        GameObject go = findGameObject(objectId);
        if (go == null) return;
        KeyframeComponent anim = go.getComponent(KeyframeComponent.class);
        if (anim != null) {
            anim.isPlaying = false;
        }
    }

    public void setKeyframeAnimationTime(String objectId, float time) {
        GameObject go = findGameObject(objectId);
        if (go == null) return;
        KeyframeComponent anim = go.getComponent(KeyframeComponent.class);
        if (anim != null) {
            anim.currentTime = time;

            updateKeyframe(go, anim, 0f);
            syncTransform(go);
        }
    }

    public void updateWorldTransforms() {
        for (GameObject go : gameObjects.values()) {
            if (go.parentId == null) {
                updateTransformRecursive(go, null, false);
            }
        }
    }

    private void updateTransformRecursive(GameObject current, GameObject parent, boolean synchronize) {
        boolean ready = synchronize && !current.pendingRebuild;
        TransformComponent parentTransform = parent == null ? null : parent.transform;
        boolean fromPhysics = ready && current.transform.poseFromPhysics && !current.transform.parentChanged(parentTransform);
        current.transform.updateWorld(parentTransform);
        if (ready) {
            if (current.transform.blockPose) {
                current.transform.pendingApply = true;
                current.transform.blockPose = false;
            }
            applyTransformToEngine(current, fromPhysics);
            if (current.hasComponent(LightComponent.class)) applyLightAndTransform(current);
        }

        for (int i = 0; i < current.childrenIds.size(); i++) {
            GameObject child = findGameObject(current.childrenIds.get(i));
            if (child != null && current.id.equals(child.parentId)) {
                updateTransformRecursive(child, current, synchronize);
            }
        }
    }

    private void updateAncestors(GameObject go) {
        GameObject parent = findGameObject(go.parentId);
        if (parent != null) updateAncestors(parent);
        go.transform.updateWorld(parent == null ? null : parent.transform);
    }

    private void loadPrefabForObject(GameObject rootGo, PrefabComponent prefabComp) {
        if (prefabComp.spawnedInstances != null) {
            for (String id : prefabComp.spawnedInstances) {
                GameObject old = findGameObject(id);
                if (old != null) {
                    rootGo.childrenIds.remove(id);
                    removeGameObject(old);
                }
            }
            prefabComp.spawnedInstances.clear();
        } else {
            prefabComp.spawnedInstances = new ArrayList<>();
        }

        if (prefabComp.prefabFilePath == null || prefabComp.prefabFilePath.isEmpty()) return;

        File file = ProjectManager.getInstance().getCurrentProject().getFile(prefabComp.prefabFilePath);
        if (file == null || !file.exists()) {
            Gdx.app.error("Prefab", "Prefab file not found: " + prefabComp.prefabFilePath);
            return;
        }

        if (!activePrefabFiles.add(file)) return;
        try {
            SceneData prefabData = readScene(new FileHandle(file));
            if (prefabData == null) return;
            registerScene(prefabData, false, rootGo);
            for (GameObject go : prefabData.gameObjects) {
                prefabComp.spawnedInstances.add(go.id);
                rebuildGameObject_internal(go);
            }
        } catch (Exception e) {
            Gdx.app.error("Prefab", "Error loading prefab", e);
        } finally {
            activePrefabFiles.remove(file);
        }
    }

    private String generateUniqueName(String baseName) {
        return generateUniqueName(baseName, java.util.Collections.emptySet());
    }

    private String generateUniqueName(String baseName, java.util.Collection<String> reserved) {
        if (baseName == null || baseName.isEmpty()) baseName = "Object";
        if (!gameObjects.containsKey(baseName) && !reserved.contains(baseName)) return baseName;
        String root = baseName.replaceAll(" \\(\\d+\\)$", "");
        int counter = 1;
        String candidate;
        do {
            candidate = root + " (" + counter++ + ")";
        } while (gameObjects.containsKey(candidate) || reserved.contains(candidate));
        return candidate;
    }

    private final Quaternion tmpApplyRotation = new Quaternion();

    private void applyTransformToEngine(GameObject go, boolean fromPhysics) {
        if (!go.transform.pendingApply || go.pendingRebuild || engine.isDisposed()) return;

        Quaternion tempRotation = tmpApplyRotation;
        go.transform.worldTransform.getRotation(tempRotation, true);


        if (Float.isNaN(tempRotation.x) || Float.isNaN(tempRotation.y) || Float.isNaN(tempRotation.z) || Float.isNaN(tempRotation.w)) {
            Log.e("SceneManager_Apply", "CRITICAL: NaN rotation detected for GameObject '" + go.id + "'. Aborting transform update for this frame to prevent engine corruption.");
            return;
        }

        if (fromPhysics) {
            ModelInstance model = engine.getModelInstance(go.id);
            if (model != null) {
                if (engine.hasActiveAI(go.id)) {
                    model.transform.setTranslation(go.transform.worldTransform.getTranslation(tmpPos));
                } else {
                    model.transform.set(go.transform.worldTransform);
                }
            }
        } else {
            engine.setWorldTransform(go.id, go.transform.worldTransform);
            go.transform.sleepingBody = null;
        }

        if (go.hasComponent(ParticleComponent.class)) {
            engine.updateParticleTransform(go.id, go.transform.worldTransform);
        }

        if (go.hasComponent(ParticleSystem3DComponent.class)) {
            engine.updateParticleTransform3D(go.id, go.transform.worldTransform);
        }
        go.transform.pendingApply = false;
    }

    public void setPosition(GameObject go, Vector3 position) {
        go.transform.position.set(position);
        syncTransform(go);
    }

    public void setRotation(GameObject go, Quaternion rotation) {
        go.transform.rotation.set(rotation);
        syncTransform(go);
    }

    public void setScale(GameObject go, Vector3 scale) {
        go.transform.scale.set(scale);
        syncTransform(go);
    }

    private void syncTransform(GameObject go) {
        if (!isCurrent(go)) return;
        GameObject parent = findGameObject(go.parentId);
        if (parent != null) updateAncestors(parent);
        updateTransformRecursive(go, parent, false);
        applyTransformToEngineRecursive(go);
    }


    public void loadAndReplaceScene(FileHandle fileHandle) {
        requestScene(fileHandle, false, false);
    }

    private void requestScene(FileHandle fileHandle, boolean additive, boolean incremental) {
        if (engine.isDisposed() || Gdx.app == null) return;
        pendingSceneRequests.incrementAndGet();
        Gdx.app.postRunnable(() -> {
            try {
                if (!engine.isDisposed()) installScene(readScene(fileHandle), additive, incremental);
            } finally {
                pendingSceneRequests.decrementAndGet();
            }
        });
    }

    private boolean isCurrent(GameObject go) {
        return go != null && !engine.isDisposed() && findGameObject(go.id) == go;
    }

    private void postToEngine(Runnable action) {
        if (engine.isDisposed() || Gdx.app == null) return;
        Gdx.app.postRunnable(() -> {
            if (!engine.isDisposed()) action.run();
        });
    }

    public void postForObject(GameObject go, Runnable action) {
        postToEngine(() -> {
            if (isCurrent(go)) action.run();
        });
    }

    public static SceneData readScene(FileHandle file) {
        if (file == null || !file.exists()) return null;
        try {
            SceneData data = newSceneJson().fromJson(SceneData.class, file.readString());
            return validScene(data) ? data : null;
        } catch (RuntimeException e) {
            if (Gdx.app != null) Gdx.app.error("SceneManager", "Failed to parse scene: " + file.path(), e);
            return null;
        }
    }

    private static boolean validScene(SceneData data) {
        if (data == null || data.gameObjects == null) return false;
        for (GameObject go : data.gameObjects) {
            if (go == null || go.transform == null || go.components == null || go.childrenIds == null
                    || go.transform.position == null || go.transform.rotation == null || go.transform.scale == null) {
                return false;
            }
            PhysicsComponent physics = go.getComponent(PhysicsComponent.class);
            if (physics != null && physics.colliders == null) physics.colliders = new ArrayList<>();
            KeyframeComponent animation = go.getComponent(KeyframeComponent.class);
            if (animation != null && animation.keyframes == null) animation.keyframes = new ArrayList<>();
        }
        return true;
    }

    public void applyShadowSettings(float size, int resolution, boolean useCSM, float factor) {
        if (engine.isDisposed()) return;
        float split = factor >= 1f && Float.isFinite(factor) ? factor : 4f;
        shadowsDisabled = resolution <= 2 || size <= 1f || !Float.isFinite(size);
        engine.setShadowsEnabled(!shadowsDisabled);
        if (shadowsDisabled) {
            disabledShadowSize = Float.isFinite(size) ? size : 0f;
            disabledShadowResolution = resolution;
            disabledUseCSM = useCSM;
            disabledCsmFactor = split;
        } else {
            engine.setShadowSettings(size, resolution, useCSM, split);
        }
    }

    public void copyShadowSettings(SceneData data) {
        data.shadowSize = shadowsDisabled ? disabledShadowSize : engine.getShadowSize();
        data.shadowResolution = shadowsDisabled ? disabledShadowResolution : engine.getShadowResolution();
        data.useCSM = shadowsDisabled ? disabledUseCSM : engine.isCSMEnabled();
        data.csmSplitFactor = shadowsDisabled ? disabledCsmFactor : engine.getCsmSplitFactor();
    }

    private void applySceneSettings(SceneData data, boolean additive) {
        if (!additive || data.ambientIntensity > 0f) setBackgroundLightIntensity(data.ambientIntensity);
        if (!additive || data.skyR != 0f || data.skyG != 0f || data.skyB != 0f) {
            setSkyColor(data.skyR, data.skyG, data.skyB);
        }
        applyShadowSettings(data.shadowSize, (int) data.shadowResolution, data.useCSM, data.csmSplitFactor);
        if (!additive || (data.skyboxPath != null && !data.skyboxPath.isEmpty())) setSkybox(data.skyboxPath);
    }

    private static void remapTargets(GameObject go, Map<String, String> ids) {
        AIComponent ai = go.getComponent(AIComponent.class);
        if (ai != null) ai.targetId = ids.getOrDefault(ai.targetId, ai.targetId);
        ParticleSystem3DComponent particles = go.getComponent(ParticleSystem3DComponent.class);
        if (particles == null || particles.subEmitters == null || particles.subEmitters.entries == null) return;
        for (ParticleSystem3DComponent.SubEmitterEntry entry : particles.subEmitters.entries) {
            if (entry != null) entry.subEmitterObjectId = ids.getOrDefault(entry.subEmitterObjectId, entry.subEmitterObjectId);
        }
    }

    private void registerScene(SceneData data, boolean additive, GameObject prefabRoot) {
        Map<String, String> ids = new HashMap<>();
        Set<String> reserved = new HashSet<>();
        for (GameObject go : data.gameObjects) {
            String oldId = go.id;
            String base = prefabRoot == null ? oldId : prefabRoot.id + "_prefab_" + oldId;
            go.id = generateUniqueName(base, reserved);
            reserved.add(go.id);
            if (oldId != null) ids.putIfAbsent(oldId, go.id);
            if (prefabRoot != null) {
                go.name = "[Prefab] " + (go.name == null ? go.id : go.name);
                go.isPrefabInstance = true;
            } else if (additive || !go.id.equals(oldId) || go.name == null || go.name.isEmpty()) {
                go.name = go.id;
            }
        }
        for (GameObject go : data.gameObjects) {
            String fallback = prefabRoot == null ? go.parentId : prefabRoot.id;
            go.parentId = ids.getOrDefault(go.parentId, fallback);
            List<String> children = new ArrayList<>();
            for (String id : go.childrenIds) {
                String child = ids.get(id);
                if (child != null && !child.equals(go.id) && !children.contains(child)) children.add(child);
            }
            go.childrenIds = children;
            remapTargets(go, ids);
            go.pendingRebuild = true;
            gameObjects.put(go.id, go);
        }
        for (GameObject go : data.gameObjects) {
            for (String childId : go.childrenIds) {
                GameObject child = findGameObject(childId);
                if (child != null && (child.parentId == null || (prefabRoot != null && prefabRoot.id.equals(child.parentId)))) {
                    child.parentId = go.id;
                }
            }
        }
        Set<String> linked = new HashSet<>();
        Set<String> path = new HashSet<>();
        for (GameObject go : data.gameObjects) {
            path.clear();
            GameObject ancestor = go;
            while (ancestor != null && reserved.contains(ancestor.id) && !linked.contains(ancestor.id)) {
                path.add(ancestor.id);
                GameObject parent = findGameObject(ancestor.parentId);
                if (parent == null || path.contains(parent.id)) {
                    ancestor.parentId = prefabRoot == null ? null : prefabRoot.id;
                    if (prefabRoot != null && !prefabRoot.childrenIds.contains(ancestor.id)) {
                        prefabRoot.childrenIds.add(ancestor.id);
                    }
                    break;
                }
                if (!parent.childrenIds.contains(ancestor.id)) parent.childrenIds.add(ancestor.id);
                ancestor = parent;
            }
            linked.addAll(path);
        }
        for (GameObject go : data.gameObjects) {
            go.childrenIds.removeIf(id -> {
                GameObject child = findGameObject(id);
                return child == null || !go.id.equals(child.parentId);
            });
        }
        updateWorldTransforms();
    }

    private void installScene(SceneData data, boolean additive, boolean incremental) {
        if (engine.isDisposed() || !validScene(data)) return;
        if (!additive) clearScene_internal();
        applySceneSettings(data, additive);
        registerScene(data, additive, null);
        for (GameObject go : data.gameObjects) {
            if (incremental) loadingQueue.addLast(go);
            else rebuildGameObject_internal(go);
        }
        if (loadingQueue.isEmpty()) findAndSetMainCamera();
    }

    private void processLoadingQueue() {
        if (loadingQueue.isEmpty()) return;
        long start = System.nanoTime();
        do {
            GameObject go = loadingQueue.removeFirst();
            if (go.pendingRebuild && isCurrent(go)) rebuildGameObject_internal(go);
        } while (!loadingQueue.isEmpty() && System.nanoTime() - start < LOADING_BUDGET_NANOS);
        if (loadingQueue.isEmpty()) findAndSetMainCamera();
    }

    public boolean isLoading() {
        return !engine.isDisposed() && (pendingSceneRequests.get() > 0 || !loadingQueue.isEmpty());
    }

    private void createRenderableForGameObject(GameObject go) {
        RenderComponent render = go.getComponent(RenderComponent.class);
        if (render != null && engine.objectExists(go.id)) engine.removeModelOnly(go.id);
        if (render != null && render.modelFileName != null && !render.modelFileName.isEmpty()) {
            String modelName = render.modelFileName;
            if (modelName.startsWith("primitive:")) {
                if (modelName.equals("primitive:cube")) engine.createCube(go.id);
                else if (modelName.equals("primitive:sphere")) engine.createSphere(go.id);
                else if (modelName.equals("primitive:cylinder")) engine.createCylinder(go.id);
            } else {
                String absolutePath;
                if (modelName.startsWith("assets://")) {
                    absolutePath = modelName.substring("assets://".length());
                } else {
                    File modelFile = ProjectManager.getInstance().getCurrentProject().getFile(modelName);
                    if (modelFile != null && modelFile.exists()) {
                        absolutePath = modelFile.getAbsolutePath();
                    } else {
                        Gdx.app.error("SceneManager", "Rebuild failed: Model file not found: " + modelName);
                        return;
                    }
                }
                if (!engine.createObject(go.id, absolutePath)) {
                    Gdx.app.error("SceneManager", "Rebuild failed: Could not create render object for " + go.id);
                    engine.createCube(go.id);
                }
            }
        }
    }

    private void rebuildPhysics(GameObject go, PhysicsComponent physics) {
        if (physics.colliders != null && !physics.colliders.isEmpty()) {
            engine.setPhysicsStateFromComponent(go.id, physics, go.transform.worldTransform);
        } else {
            engine.setPhysicsState(go.id, physics.state, physics.shape, physics.mass, go.transform.worldTransform);
        }
        engine.setFriction(go.id, physics.friction);
        engine.setRestitution(go.id, physics.restitution);
        go.transform.sleepingBody = null;
    }

    private void rebuildComponentsForGameObject(GameObject go) {
        PhysicsComponent physics = go.getComponent(PhysicsComponent.class);
        if (physics != null) rebuildPhysics(go, physics);

        LightComponent light = go.getComponent(LightComponent.class);
        if (light != null) {
            engine.createEditorProxy(go.id);
            applyLightAndTransform(go);
        }

        CameraComponent camera = go.getComponent(CameraComponent.class);
        if (camera != null) {
            engine.createCameraProxy(go.id);
        }

        AnimationComponent anim = go.getComponent(AnimationComponent.class);
        if (anim != null && anim.animationName != null) {
            engine.playAnimation(go.id, anim.animationName, anim.loops, anim.speed, anim.transitionTime);
        }

        MaterialComponent material = go.getComponent(MaterialComponent.class);
        if (material != null) {
            engine.applyPBRMaterial(go.id, material);
        }
    }



    public GameObject createGameObject(String baseName) {
        GameObject go = new GameObject(generateUniqueName(baseName));
        gameObjects.put(go.id, go);
        return go;
    }


    public boolean renameGameObject(GameObject go, String newName) {
        if (!isCurrent(go) || newName == null || newName.isEmpty()) {
            return false;
        }
        String oldId = go.id;

        if (oldId.equals(newName)) {
            return true;
        }
        if (gameObjects.containsKey(newName)) return false;

        if (go.parentId != null) {
            GameObject parent = findGameObject(go.parentId);
            if (parent != null) {
                int index = parent.childrenIds.indexOf(oldId);
                if (index >= 0) parent.childrenIds.set(index, newName);
                else parent.childrenIds.add(newName);
            }
        }

        for (String childId : go.childrenIds) {
            GameObject child = findGameObject(childId);
            if (child != null) {
                child.parentId = newName;
            }
        }

        gameObjects.remove(oldId);

        go.id = newName;
        go.name = newName;

        gameObjects.put(go.id, go);

        Map<String, String> renamed = java.util.Collections.singletonMap(oldId, newName);
        for (GameObject owner : gameObjects.values()) {
            remapTargets(owner, renamed);
            PrefabComponent prefab = owner.getComponent(PrefabComponent.class);
            if (prefab != null && prefab.spawnedInstances != null) {
                java.util.Collections.replaceAll(prefab.spawnedInstances, oldId, newName);
            }
        }
        for (BoneAttachment att : activeAttachments) {
            if (att.childId.equals(oldId)) {
                att.childId = newName;
            }
            if (att.parentModelId.equals(oldId)) {
                att.parentModelId = newName;
            }
        }
        for (CameraAttachment att : cameraAttachments) {
            if (att.childId.equals(oldId)) {
                att.childId = newName;
            }
        }

        if (Thread.currentThread() == renderThread) engine.renameObject(oldId, newName);
        else postToEngine(() -> engine.renameObject(oldId, newName));

        return true;
    }


    public GameObject duplicateGameObject(GameObject original) {
        if (!isCurrent(original)) return null;

        List<GameObject> newObjects = new ArrayList<>();
        Map<String, String> oldIdToNewId = new HashMap<>();

        GameObject newRoot = cloneRecursive(original, newObjects, oldIdToNewId);

        for (GameObject copy : newObjects) {
            if (copy.parentId != null) {
                String newParentId = oldIdToNewId.get(copy.parentId);
                if (newParentId != null) {
                    copy.parentId = newParentId;
                }
            }
        }

        if (newRoot != null) {
            newRoot.parentId = original.parentId;
        }

        for (GameObject copy : newObjects) {
            remapTargets(copy, oldIdToNewId);
            copy.pendingRebuild = true;
            gameObjects.put(copy.id, copy);
        }
        postToEngine(() -> {
            for (GameObject copy : newObjects) {
                rebuildGameObject_internal(copy);
            }
        });

        if (newRoot != null && newRoot.parentId != null) {
            GameObject parent = findGameObject(newRoot.parentId);
            if (parent != null && !parent.childrenIds.contains(newRoot.id)) {
                parent.childrenIds.add(newRoot.id);
            }
        }

        updateWorldTransforms();
        return newRoot;
    }

    private GameObject cloneRecursive(GameObject original, List<GameObject> copies, Map<String, String> idMapping) {
        String objectAsJson = json.toJson(original);
        GameObject copy = json.fromJson(GameObject.class, objectAsJson);

        copy.name = generateUniqueName(original.name, idMapping.values());
        copy.id = copy.name;

        copies.add(copy);
        idMapping.put(original.id, copy.id);

        List<String> originalChildrenIds = new ArrayList<>(copy.childrenIds);
        copy.childrenIds.clear();

        for (String childId : originalChildrenIds) {
            GameObject originalChild = findGameObject(childId);
            if (originalChild != null && !originalChild.isPrefabInstance && !idMapping.containsKey(childId)) {
                GameObject newChild = cloneRecursive(originalChild, copies, idMapping);
                copy.childrenIds.add(newChild.id);
            }
        }
        return copy;
    }

    private final Matrix4 tmpMatInv = new Matrix4();
    private final Ray tmpRayLocal = new Ray();
    private final Vector3 tmpIntersectionLocal = new Vector3();
    private final Vector3 tmpIntersectionWorld = new Vector3();
    private final BoundingBox tmpBounds = new BoundingBox();

    public GameObject getObjectByRaycast(Ray ray) {
        GameObject bestCandidate = null;
        float closestDistance = Float.MAX_VALUE;

        for (GameObject go : gameObjects.values()) {
            if (go.pendingRebuild || !isObjectActiveInHierarchy(go)) continue;

            ModelInstance instance = engine.getModelInstance(go.id);
            if (instance == null) {
                if (go.hasComponent(LightComponent.class) || go.hasComponent(CameraComponent.class)
                        || go.hasComponent(ParticleComponent.class) || go.hasComponent(ParticleSystem3DComponent.class)
                        || go.hasComponent(AudioComponent.class)) {
                    instance = engine.getEditorProxies().get(go.id);
                }
            }

            if (instance == null) continue;

            float dist = checkRayIntersection(ray, instance);

            if (dist >= 0 && dist < closestDistance) {
                closestDistance = dist;
                bestCandidate = go;
            }
        }

        return bestCandidate;
    }

    private float checkRayIntersection(Ray ray, ModelInstance instance) {
        if (Math.abs(instance.transform.det()) < 0.000001f) return -1f;
        instance.calculateBoundingBox(tmpBounds);

        tmpMatInv.set(instance.transform).inv();

        tmpRayLocal.set(ray).mul(tmpMatInv);

        if (Intersector.intersectRayBounds(tmpRayLocal, tmpBounds, tmpIntersectionLocal)) {
            tmpIntersectionWorld.set(tmpIntersectionLocal).mul(instance.transform);

            return ray.origin.dst(tmpIntersectionWorld);
        }

        return -1f;
    }


    public void rotate(GameObject go, Quaternion deltaRotation) {
        if (go == null) return;
        go.transform.rotation.mulLeft(deltaRotation).nor();
        syncTransform(go);
    }


    public SceneData getCurrentSceneData() {
        SceneData sceneData = new SceneData();
        for (GameObject go : gameObjects.values()) {
            if (go.isPrefabInstance) continue;
            PrefabComponent p = go.getComponent(PrefabComponent.class);
            if (p != null && p.spawnedInstances != null && !p.spawnedInstances.isEmpty()) {
                GameObject saveGo = json.fromJson(GameObject.class, json.toJson(go));
                if (saveGo != null) {
                    saveGo.childrenIds.removeAll(p.spawnedInstances);
                    sceneData.gameObjects.add(saveGo);
                } else {
                    sceneData.gameObjects.add(go);
                }
            } else {
                sceneData.gameObjects.add(go);
            }
        }
        sceneData.skyR = skyR;
        sceneData.skyG = skyG;
        sceneData.skyB = skyB;
        sceneData.skyboxPath = skyboxPath;
        sceneData.ambientIntensity = ambientIntensity;
        copyShadowSettings(sceneData);
        sceneData.renderSettings = engine.getSceneSettings();
        return sceneData;
    }


    public void loadSceneFromData(SceneData sceneData) {
        installScene(sceneData, false, false);
    }

    public void setSkybox(String texturePath) {
        this.skyboxPath = texturePath;
        if (Thread.currentThread() == renderThread) applySkybox(texturePath);
        else postToEngine(() -> applySkybox(texturePath));
    }

    private void applySkybox(String texturePath) {
        if (engine.isDisposed() || !java.util.Objects.equals(texturePath, skyboxPath)) return;
        if (texturePath != null && !texturePath.isEmpty()) {
            File textureFile = ProjectManager.getInstance().getCurrentProject().getFile(texturePath);
            if (textureFile != null && textureFile.isFile()) {
                engine.setSkybox(textureFile.getAbsolutePath());
            } else {
                Gdx.app.error("SceneManager", "Skybox texture not found, clearing: " + texturePath);
                engine.setSkybox(null);
            }
        } else {
            engine.setSkybox(null);
        }
    }

    public void removeGameObject(GameObject go) {
        if (!isCurrent(go)) return;
        if (Thread.currentThread() != renderThread && Gdx.app != null) {
            postForObject(go, () -> removeGameObjectInternal(go));
        } else {
            removeGameObjectInternal(go);
        }
    }

    private void removeGameObjectInternal(GameObject go) {
        if (go == null || !gameObjects.remove(go.id, go)) return;
        go.pendingRebuild = false;
        detachObject(go.id);
        activeAttachments.removeIf(a -> go.id.equals(a.parentModelId));
        resetAudio(go);

        List<String> childrenIdsCopy = new ArrayList<>(go.childrenIds);
        for (String childId : childrenIdsCopy) {
            GameObject child = findGameObject(childId);
            if (child != null && go.id.equals(child.parentId)) removeGameObjectInternal(child);
        }

        if (go.parentId != null) {
            GameObject parent = findGameObject(go.parentId);
            if (parent != null) {
                parent.childrenIds.remove(go.id);
            }
        }

        engine.removeObject(go.id);
        engine.removeEditorProxy(go.id);
        if (go.hasComponent(LightComponent.class)) {
            disableLight(go);
        }

        if (go.hasComponent(ParticleComponent.class)) {
            engine.removeParticleEffect(go.id);
        }

        if (go.hasComponent(ParticleSystem3DComponent.class)) {
            engine.removeParticleEffect3D(go.id);
        }
        if (go == mainCameraObject) findAndSetMainCamera();
    }

    public GameObject findGameObject(String id) {
        return id == null ? null : gameObjects.get(id);
    }

    public Map<String, GameObject> getAllGameObjects() {
        return gameObjects;
    }




    public void setRenderComponent(GameObject go, String modelFileName) {
        if (!isCurrent(go)) return;
        RenderComponent render = go.getComponent(RenderComponent.class);
        if (render == null) {
            render = new RenderComponent();
            go.addComponent(render);
        }
        render.modelFileName = modelFileName;
        RenderComponent requested = render;
        postForObject(go, () -> {
            if (go.pendingRebuild || go.getComponent(RenderComponent.class) != requested
                    || !java.util.Objects.equals(requested.modelFileName, modelFileName)) return;
            resetAudio(go);
            rebuildModel(go);
        });
    }

    public void setAnimationComponent(GameObject go, AnimationComponent animComponent) {
        if (go == null) return;

        go.replaceComponent(AnimationComponent.class, animComponent);
        playAnimationFromComponent(go);
    }



    public void setPhysicsComponent(GameObject go, ThreeDManager.PhysicsState state, ThreeDManager.PhysicsShape shape, float mass) {
        postForObject(go, () -> {
            PhysicsComponent physics = go.getComponent(PhysicsComponent.class);
            if (physics == null) {
                physics = new PhysicsComponent();
                go.addComponent(physics);
            }

            physics.state = state;
            physics.shape = shape;
            physics.mass = mass;
            physics.colliders.clear();
            if (state == ThreeDManager.PhysicsState.STATIC || state == ThreeDManager.PhysicsState.DYNAMIC) {
                ColliderShapeData singleCollider = new ColliderShapeData();
                switch (shape) {
                    case SPHERE:
                        singleCollider.type = ColliderShapeData.ShapeType.SPHERE;
                        break;
                    case CAPSULE:
                        singleCollider.type = ColliderShapeData.ShapeType.CAPSULE;
                        break;
                    case BOX:
                    default:
                        singleCollider.type = ColliderShapeData.ShapeType.BOX;
                        break;
                }



                physics.colliders.add(singleCollider);
            }



            updateAncestors(go);
            engine.setPhysicsState(go.id, state, shape, mass, go.transform.worldTransform);
            go.transform.sleepingBody = null;
            if (!isObjectActiveInHierarchy(go)) engine.setObjectVisibility(go.id, false);
        });
    }


    public void setPhysicsComponent(GameObject go, PhysicsComponent component) {
        if (!isCurrent(go)) return;
        boolean editing = go.getComponent(PhysicsComponent.class) == component;
        postForObject(go, () -> {
            if (editing && go.getComponent(PhysicsComponent.class) != component) return;
            go.replaceComponent(PhysicsComponent.class, component);
            if (component == null) {
                engine.removePhysicsBody(go.id);
                return;
            }
            updateAncestors(go);
            rebuildPhysics(go, component);
            if (!isObjectActiveInHierarchy(go)) engine.setObjectVisibility(go.id, false);
        });
    }


    public void setLightComponent(GameObject go, LightComponent lightData) {
        if (!isCurrent(go)) return;
        if (lightData == null) {
            removeLightComponent(go);
            return;
        }
        boolean editing = go.getComponent(LightComponent.class) == lightData;
        postForObject(go, () -> {
            if (editing && go.getComponent(LightComponent.class) != lightData) return;
            boolean wasLightBefore = go.hasComponent(LightComponent.class);
            if (wasLightBefore) disableLight(go);
            go.replaceComponent(LightComponent.class, lightData);

            if (!wasLightBefore) {
                engine.createEditorProxy(go.id);
            }

            applyLightAndTransform(go);
        });
    }

    public void setCameraComponent(GameObject go, CameraComponent cameraData) {
        if (!isCurrent(go)) return;
        boolean editing = go.getComponent(CameraComponent.class) == cameraData;
        postForObject(go, () -> {
            if (editing && go.getComponent(CameraComponent.class) != cameraData) return;
            boolean wasCameraBefore = go.hasComponent(CameraComponent.class);
            go.replaceComponent(CameraComponent.class, cameraData);

            if (cameraData == null) {
                engine.removeEditorProxy(go.id);
            } else if (!wasCameraBefore) {
                engine.createCameraProxy(go.id);
            }


            findAndSetMainCamera();
        });
    }


    private void applyCameraComponentToEngine(GameObject go, CameraComponent camComp) {
        engine.setCameraFov(camComp.fieldOfView, camComp.nearPlane, camComp.farPlane);
        applyCameraPose(go);
    }

    private void applyCameraPose(GameObject go) {
        go.transform.worldTransform.getTranslation(tmpPos);
        go.transform.worldTransform.getRotation(tmpRot, true);
        engine.setCameraPosition(tmpPos.x, tmpPos.y, tmpPos.z);
        engine.setCameraRotation(tmpRot);
    }







    public void playAnimation(GameObject go, String animationName, int loops, float speed, float transitionTime) {
        engine.playAnimation(go.id, animationName, loops, speed, transitionTime);
    }

    public void stopAnimation(GameObject go) {
        engine.stopAnimation(go.id);
    }



    public void castRay(String rayName, Vector3 from, Vector3 direction) {
        engine.castRay(rayName, from, direction);
    }

    public GameObject getRaycastHitObject(String rayName) {
        String hitId = engine.getRaycastHitObjectId(rayName);
        if (hitId != null && !hitId.isEmpty()) {
            return findGameObject(hitId);
        }
        return null;
    }

    public float getRaycastDistance(String rayName) {
        return engine.getRaycastDistance(rayName);
    }

    public float skyR = 0.1f;
    public float skyG = 0.2f;
    public float skyB = 0.3f;
    public float ambientIntensity = 1f;

    public void setBackgroundLightIntensity(float ambientIntensity) {
        this.ambientIntensity = ambientIntensity;
        engine.setBackgroundLightIntensity(ambientIntensity);
    }

    public void setSkyColor(float r, float g, float b) {
        skyR = r;
        skyG = g;
        skyB = b;
        engine.setSkyColor(skyR, skyG, skyB);
    }


    public GameObject findObjectByName(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        for (GameObject go : gameObjects.values()) {
            if (name.equalsIgnoreCase(go.name)) {
                return go;
            }
        }
        return null;
    }


    public List<GameObject> findObjectsByName(String name) {
        List<GameObject> foundObjects = new ArrayList<>();
        if (name == null || name.isEmpty()) {
            return foundObjects;
        }
        for (GameObject go : gameObjects.values()) {
            if (name.equalsIgnoreCase(go.name)) {
                foundObjects.add(go);
            }
        }
        return foundObjects;
    }



    private final Json json = newSceneJson();


    public void saveScene(FileHandle fileHandle) {
        SceneData sceneData = getCurrentSceneData();

        json.setOutputType(JsonWriter.OutputType.json);
        json.setUsePrototypes(false);
        json.setIgnoreUnknownFields(true);

        String sceneJson = json.toJson(sceneData);

        FileHandle tmpHandle = Gdx.files.absolute(fileHandle.path() + ".tmp");
        tmpHandle.writeString(sceneJson, false);
        FileHandle backupHandle = Gdx.files.absolute(fileHandle.path() + ".bak");
        boolean hadTarget = fileHandle.exists();
        if (hadTarget) {
            if (backupHandle.exists()) {
                backupHandle.delete();
            }
            if (!fileHandle.file().renameTo(backupHandle.file())) {
                throw new GdxRuntimeException("Could not back up scene file " + fileHandle.path());
            }
        }
        if (!tmpHandle.file().renameTo(fileHandle.file())) {
            if (hadTarget) {
                backupHandle.file().renameTo(fileHandle.file());
            }
            throw new GdxRuntimeException("Could not move scene temp file to " + fileHandle.path());
        }
        if (hadTarget) {
            backupHandle.delete();
        }
        Gdx.app.log("SceneManager", "Scene saved to " + fileHandle.path());
    }


    public void loadScene(FileHandle fileHandle) {
        requestScene(fileHandle, false, true);
    }

    public void queueScene(SceneData data) {
        installScene(data, false, true);
    }

    private void rebuildModel(GameObject go) {
        updateAncestors(go);
        createRenderableForGameObject(go);
        if (engine.isDisposed()) return;
        go.transform.pendingApply = true;
        applyTransformToEngine(go, false);
        rebuildComponentsForGameObject(go);
        if (!isObjectActiveInHierarchy(go)) engine.setObjectVisibility(go.id, false);
    }

    private void rebuildGameObject_internal(GameObject go) {
        if (!isCurrent(go)) return;
        go.pendingRebuild = false;
        resetAudio(go);
        KeyframeComponent anim = go.getComponent(KeyframeComponent.class);
        if (anim != null && anim.autoStart && !isEditorMode) {
            anim.isPlaying = true;
            anim.currentTime = 0f;
            updateKeyframe(go, anim, 0f);
        }
        rebuildModel(go);
        if (engine.isDisposed()) return;

        PostProcessingComponent pp = go.getComponent(PostProcessingComponent.class);
        if (pp != null) {
            engine.updatePostProcessing(pp);
        }

        ParticleSystem3DComponent newParticle = go.getComponent(ParticleSystem3DComponent.class);


        if (newParticle != null) {
            engine.createParticleProxy(go.id);
            engine.updateParticleEffect3D(go.id, newParticle, go.transform.worldTransform);
        }


        ParticleComponent oldParticle = go.getComponent(ParticleComponent.class);
        if (oldParticle != null && newParticle == null) {
            engine.createParticleProxy(go.id);
            engine.updateParticleEffect(go.id, oldParticle, go.transform.worldTransform);
        }

        PrefabComponent prefab = go.getComponent(PrefabComponent.class);
        if (prefab != null) {
            loadPrefabForObject(go, prefab);
        }
    }

    public void repositionObjectAndChildren(GameObject root, Vector3 newWorldPosition) {
        if (!isCurrent(root)) return;
        GameObject parent = findGameObject(root.parentId);
        if (parent == null) {
            setPosition(root, newWorldPosition);
        } else {
            updateAncestors(parent);
            if (Math.abs(parent.transform.worldTransform.det()) < 0.000001f) return;
            setPosition(root, tmpPos.set(newWorldPosition).mul(tmpMat1.set(parent.transform.worldTransform).inv()));
        }
    }

    private void applyTransformToEngineRecursive(GameObject go) {
        if (go == null) return;

        applyTransformToEngine(go, false);
        if (!go.pendingRebuild && go.hasComponent(LightComponent.class)) applyLightAndTransform(go);

        for (String childId : go.childrenIds) {
            GameObject child = findGameObject(childId);
            if (child != null && go.id.equals(child.parentId)) {
                applyTransformToEngineRecursive(child);
            }
        }
    }

    public void rebuildGameObject(GameObject go) {
        if (!isCurrent(go) || go.pendingRebuild || Gdx.app == null) return;
        go.pendingRebuild = true;
        postForObject(go, () -> rebuildGameObject_internal(go));
    }

    private void clearScene_internal() {
        loadingQueue.clear();
        for (GameObject go : gameObjects.values()) resetAudio(go);
        gameObjects.clear();
        activeAttachments.clear();
        cameraAttachments.clear();
        this.skyboxPath = null;
        mainCameraObject = null;
        sunOwner = null;
        engine.clearScene();
    }


    public void clearScene() {
        postToEngine(this::clearScene_internal);
    }

    public void playAnimationFromComponent(GameObject go) {
        AnimationComponent anim = go.getComponent(AnimationComponent.class);
        if (anim == null || anim.animationName == null) {
            postForObject(go, () -> engine.stopAnimation(go.id));
            return;
        }
        postForObject(go, () -> {
            engine.playAnimation(go.id, anim.animationName, anim.loops, anim.speed, anim.transitionTime);
        });
    }

    public Array<String> getAnimationNames(GameObject go) {
        return engine.getAnimationNames(go.id);
    }




    public void removeRenderComponent(GameObject go) {
        if (go == null || !go.hasComponent(RenderComponent.class)) return;

        go.components.removeIf(c -> c instanceof RenderComponent);
        postForObject(go, () -> engine.removeModelOnly(go.id));
    }


    public void removePhysicsComponent(GameObject go) {
        if (go == null || !go.hasComponent(PhysicsComponent.class)) return;

        go.components.removeIf(c -> c instanceof PhysicsComponent);
        postForObject(go, () -> engine.removePhysicsBody(go.id));
    }


    public void removeLightComponent(GameObject go) {
        if (go == null) return;

        go.components.removeIf(c -> c instanceof LightComponent);
        postForObject(go, () -> {
            disableLight(go);
            engine.removeEditorProxy(go.id);
        });
    }

    private void disableLight(GameObject go) {
        engine.removePBRLight(go.id);
        if (go == sunOwner) {
            sunOwner = null;
            engine.setRealisticSunLight(0f, -1f, 0f, 0f);
        }
    }

    private void applyLightAndTransform(GameObject go) {
        LightComponent light = go.getComponent(LightComponent.class);
        if (light == null) return;

        if (!isObjectActiveInHierarchy(go)) {
            disableLight(go);
            return;
        }

        go.transform.worldTransform.getTranslation(tmpPos);
        engine.updateEditorProxyPosition(go.id, tmpPos);
        go.transform.worldTransform.getRotation(tmpRot, true);

        float r = light.color.r, g = light.color.g, b = light.color.b;

        switch (light.type) {
            case SPOT:
                Vector3 spotDir = tmpScale;
                spotDir.set(0, 0, -1);
                tmpRot.transform(spotDir);
                engine.setSpotLight(go.id, tmpPos.x, tmpPos.y, tmpPos.z, spotDir.x, spotDir.y, spotDir.z,
                        r, g, b, light.intensity, light.cutoffAngle, light.exponent, light.range);
                break;
            case POINT:
                engine.setPointLight(go.id, tmpPos.x, tmpPos.y, tmpPos.z, r, g, b, light.intensity, light.range);
                break;
            case DIRECTIONAL:
                if (sunOwner != go) engine.removePBRLight(go.id);
                sunOwner = go;
                Vector3 sunDir = tmpScale;
                sunDir.set(0, 0, -1);
                tmpRot.transform(sunDir);
                engine.setRealisticSunLight(sunDir.x, sunDir.y, sunDir.z, light.intensity);
                engine.setSunLightColor(r, g, b);
                light.direction.set(sunDir);
                break;
        }
    }

    public void setRestitution(String id, float restitution) {
        postToEngine(() -> engine.setRestitution(id, restitution));
    }

    public void setFriction(String id, float friction) {
        postToEngine(() -> engine.setFriction(id, friction));
    }

    public Json getJson() {
        return json;
    }

    public GameObject createPrimitive(String type) {
        String baseName = type.substring(0, 1).toUpperCase() + type.substring(1);
        GameObject go = createGameObject(baseName);

        RenderComponent render = new RenderComponent();
        render.modelFileName = "primitive:" + type;
        go.addComponent(render);
        go.addComponent(new MaterialComponent());
        go.transform.scale.set(0.1f, 0.1f, 0.1f);
        rebuildGameObject(go);
        return go;
    }

    public void setMaterialComponent(GameObject go, MaterialComponent component) {
        if (!isCurrent(go)) return;
        boolean editing = go.getComponent(MaterialComponent.class) == component;
        postForObject(go, () -> {
            if (editing && go.getComponent(MaterialComponent.class) != component) return;
            go.replaceComponent(MaterialComponent.class, component);
            if (component != null) {
                engine.applyPBRMaterial(go.id, component);
            }
        });
    }

    public boolean isObjectActiveInHierarchy(GameObject go) {
        int remaining = gameObjects.size() + 1;
        while (go != null && go.isActive && remaining-- > 0) {
            if (go.parentId == null) return true;
            go = findGameObject(go.parentId);
        }
        return false;
    }

    public void setObjectActive(GameObject go, boolean active) {
        if (!isCurrent(go)) return;
        if (Thread.currentThread() != renderThread) {
            postForObject(go, () -> applyActiveState(go, active));
            return;
        }
        applyActiveState(go, active);
    }

    private void applyActiveState(GameObject go, boolean active) {
        go.isActive = active;
        updateAncestors(go);
        updateTransformRecursive(go, findGameObject(go.parentId), false);
        updateVisibilityRecursive(go);
        findAndSetMainCamera();
    }

    private void updateVisibilityRecursive(GameObject go) {
        if (go == null) return;

        boolean shouldBeVisible = isObjectActiveInHierarchy(go);

        if (!go.pendingRebuild) {
            engine.setObjectVisibility(go.id, shouldBeVisible);
            if (!shouldBeVisible) resetAudio(go);
            if (go.hasComponent(LightComponent.class)) applyLightAndTransform(go);
            if (shouldBeVisible) {
                go.transform.pendingApply = true;
                applyTransformToEngine(go, false);
            }
        }

        for (String childId : go.childrenIds) {
            GameObject child = findGameObject(childId);
            if (child != null && go.id.equals(child.parentId)) updateVisibilityRecursive(child);
        }
    }

    public void setParent(GameObject child, GameObject parent) {
        postForObject(child, () -> setParentInternal(child, parent));
    }

    public void removeParent(GameObject child) {
        setParent(child, null);
    }

    public void setParentInternal(GameObject child, GameObject parent) {
        if (!isCurrent(child) || child == parent || (parent != null && !isCurrent(parent))) return;

        if (parent != null && isDescendant(parent, child)) {
            Log.e("SceneManager", "Cannot set parent: would create a cycle in hierarchy.");
            return;
        }

        updateWorldTransforms();
        if (parent != null && Math.abs(parent.transform.worldTransform.det()) < 0.000001f) {
            Log.e("SceneManager", "Cannot attach to a parent with zero scale.");
            return;
        }
        boolean wasActive = isObjectActiveInHierarchy(child);
        Matrix4 childWorldTransform = new Matrix4(child.transform.worldTransform);
        Vector3 worldPos = new Vector3();
        Quaternion worldRot = new Quaternion();
        Vector3 worldScale = new Vector3();
        child.transform.worldTransform.getTranslation(worldPos);
        child.transform.worldTransform.getRotation(worldRot, true);
        child.transform.worldTransform.getScale(worldScale);

        if (child.parentId != null) {
            GameObject oldParent = findGameObject(child.parentId);
            if (oldParent != null) {
                oldParent.childrenIds.remove(child.id);
            }
        }
        child.parentId = null;

        if (parent != null) {
            child.parentId = parent.id;
            if (!parent.childrenIds.contains(child.id)) {
                parent.childrenIds.add(child.id);
            }
            Matrix4 parentWorldTransform = parent.transform.worldTransform;
            Matrix4 parentWorldInverse = new Matrix4(parentWorldTransform).inv();
            Matrix4 newLocalTransform = parentWorldInverse.mul(childWorldTransform);
            newLocalTransform.getTranslation(child.transform.position);
            newLocalTransform.getRotation(child.transform.rotation, true);
            newLocalTransform.getScale(child.transform.scale);
        } else {
            child.transform.position.set(worldPos);
            child.transform.rotation.set(worldRot);
            child.transform.scale.set(worldScale);
        }
        updateWorldTransforms();
        if (wasActive != isObjectActiveInHierarchy(child)) {
            updateVisibilityRecursive(child);
            findAndSetMainCamera();
        }
    }

    private boolean isDescendant(GameObject potentialDescendant, GameObject ancestor) {
        if (potentialDescendant.parentId == null) {
            return false;
        }
        if (potentialDescendant.parentId.equals(ancestor.id)) {
            return true;
        }
        GameObject nextParent = findGameObject(potentialDescendant.parentId);
        if (nextParent == null) {
            return false;
        }
        return isDescendant(nextParent, ancestor);
    }

    public GameObject cloneGameObject(GameObject original, String newName) {
        if (!isCurrent(original)) return null;
        if (newName == null) {
            newName = generateUniqueName(original.name);
        }
        if (newName.isEmpty() || gameObjects.containsKey(newName)) {
            return null;
        }

        List<GameObject> newObjects = new ArrayList<>();
        Map<String, String> oldToNewId = new HashMap<>();

        GameObject newRoot = cloneRecursiveInternal(original, newObjects, oldToNewId, newName);

        for (GameObject go : newObjects) {
            remapTargets(go, oldToNewId);
            go.pendingRebuild = true;
            gameObjects.put(go.id, go);
        }

        updateWorldTransforms();

        postToEngine(() -> {
            for (GameObject go : newObjects) {
                rebuildGameObject_internal(go);
            }
        });

        return newRoot;
    }

    private GameObject cloneRecursiveInternal(GameObject original, List<GameObject> list, Map<String, String> idMap, String newName) {
        String jsonStr = json.toJson(original);
        GameObject copy = json.fromJson(GameObject.class, jsonStr);

        copy.id = (newName != null) ? newName : generateUniqueName(original.name, idMap.values());
        copy.name = copy.id;
        copy.parentId = null;

        list.add(copy);
        idMap.put(original.id, copy.id);

        List<String> oldChildren = new ArrayList<>(copy.childrenIds);
        copy.childrenIds.clear();

        for (String oldChildId : oldChildren) {
            GameObject oldChild = findGameObject(oldChildId);
            if (oldChild != null && !oldChild.isPrefabInstance && !idMap.containsKey(oldChildId)) {
                GameObject newChild = cloneRecursiveInternal(oldChild, list, idMap, null);
                newChild.parentId = copy.id;
                copy.childrenIds.add(newChild.id);
            }
        }
        return copy;
    }


    public void loadAndAddScene(FileHandle fileHandle) {
        requestScene(fileHandle, true, true);
    }

    public void bakeByPrefix(String prefix, String newId) {
        engine.bakeObjectsByPrefix(prefix, newId);

        List<String> toRemove = new ArrayList<>();
        for (String id : gameObjects.keySet()) {
            if (id.startsWith(prefix) && !id.equals("player") && !id.equals(newId)) {
                toRemove.add(id);
            }
        }

        for (String id : toRemove) {
            gameObjects.remove(id);
        }

        if (!gameObjects.containsKey(newId)) {
            GameObject bakedGo = new GameObject(newId);
            gameObjects.put(newId, bakedGo);
        }

        updateWorldTransforms();
    }

    public void promoteLightToGameObject(String lightId) {
        if (gameObjects.containsKey(lightId)) return;

        boolean found = false;
        LightComponent lightComp = new LightComponent();
        Vector3 pos = new Vector3();
        Quaternion rot = new Quaternion();

        if (engine.getPointLights().containsKey(lightId)) {
            lightComp.type = LightComponent.LightType.POINT;
            net.mgsx.gltf.scene3d.lights.PointLightEx pl = engine.getPointLights().get(lightId);
            if (pl != null) {
                lightComp.color.set(pl.color);
                lightComp.intensity = pl.intensity;
                lightComp.range = pl.range != null ? pl.range : 0f;
                pos.set(pl.position);
                found = true;
            }
        } else if (engine.getSpotLights().containsKey(lightId)) {
            lightComp.type = LightComponent.LightType.SPOT;
            net.mgsx.gltf.scene3d.lights.SpotLightEx sl = engine.getSpotLights().get(lightId);
            if (sl != null) {
                lightComp.color.set(sl.color);
                lightComp.intensity = sl.intensity;
                lightComp.range = sl.range != null ? sl.range : 0f;
                lightComp.cutoffAngle = (sl.cutoffAngle + 1000f) * (360f / 2000f);
                lightComp.exponent = sl.exponent / 1000f;
                pos.set(sl.position);

                Vector3 forward = new Vector3(0, 0, -1);
                Vector3 dir = sl.direction.cpy().nor();
                if (forward.isCollinearOpposite(dir, 0.01f)) {
                    rot.setEulerAngles(0, 180, 0);
                } else if (forward.isCollinear(dir, 0.01f)) {
                    rot.idt();
                } else {
                    rot.setFromCross(forward, dir);
                }
                found = true;
            }
        }

        if (!found) return;

        GameObject go = new GameObject(lightId);
        go.transform.position.set(pos);
        go.transform.rotation.set(rot);
        go.transform.scale.set(1, 1, 1);
        go.transform.worldTransform.set(pos, rot, go.transform.scale);

        go.addComponent(lightComp);

        RenderComponent renderComp = new RenderComponent();
        renderComp.modelFileName = "primitive:sphere";
        go.addComponent(renderComp);

        go.transform.scale.set(0.01f, 0.01f, 0.01f);

        MaterialComponent matComp = new MaterialComponent();
        matComp.baseColor = new Color(0, 0, 0, 0);
        matComp.metallic = 0f;
        matComp.roughness = 1f;
        go.addComponent(matComp);

        gameObjects.put(lightId, go);

        rebuildGameObject_internal(go);
    }

    public void applyShaderToImage(String filename, String vertexCode, String fragmentCode) {
        engine.applyShaderToImage(filename, vertexCode, fragmentCode);
    }

    private static class CameraAttachment {
        String childId;
        Matrix4 localOffsetMat = new Matrix4();

        public CameraAttachment(String id, Matrix4 offset) {
            this.childId = id;
            this.localOffsetMat.set(offset);
        }
    }
    private final List<CameraAttachment> cameraAttachments = new ArrayList<>();

    public void attachObjectToCamera(String objectId) {
        if (gameObjects.containsKey(objectId)) {
            detachObject(objectId);
            GameObject go = findGameObject(objectId);
            com.badlogic.gdx.graphics.Camera cam = engine.getCamera();
            if (go != null && cam != null) {
                Matrix4 camWorld = new Matrix4(cam.view).inv();
                Matrix4 offset = new Matrix4(camWorld).inv().mul(go.transform.worldTransform);
                cameraAttachments.add(new CameraAttachment(objectId, offset));
            }
        } else {
            engine.attachObjectToCamera(objectId);
        }
    }

    public void attachObjectToCamera(String objectId, float offsetX, float offsetY, float offsetZ) {
        if (gameObjects.containsKey(objectId)) {
            detachObject(objectId);
            Matrix4 offset = new Matrix4();
            offset.setTranslation(offsetX, offsetY, offsetZ);
            cameraAttachments.add(new CameraAttachment(objectId, offset));
        } else {
            engine.attachObjectToCamera(objectId, offsetX, offsetY, offsetZ);
        }
    }

    public void detachObjectFromCamera(String objectId) {
        cameraAttachments.removeIf(a -> a.childId.equals(objectId));
        engine.detachObjectFromCamera(objectId);
    }

    public void setCameraTracking(String targetId, int mode, float px, float py, float pz, float yaw, float pitch, float roll) {
        engine.setCameraTracking(targetId, mode, px, py, pz, yaw, pitch, roll);
    }

    public void removeObjectsByPrefix(String prefix) {
        if (prefix == null || prefix.isEmpty()) return;

        postToEngine(() -> {
            java.util.List<GameObject> toRemove = new java.util.ArrayList<>();
            for (java.util.Map.Entry<String, GameObject> entry : gameObjects.entrySet()) {
                if (entry.getKey().startsWith(prefix)) {
                    toRemove.add(entry.getValue());
                }
            }

            for (GameObject go : toRemove) {
                removeGameObject(go);
            }

            engine.removeObjectsByPrefix(prefix);
        });
    }
}
