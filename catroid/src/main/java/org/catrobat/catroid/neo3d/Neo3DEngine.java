package org.catrobat.catroid.neo3d;

import android.content.Context;
import android.util.Log;
import android.view.SurfaceView;

import org.catrobat.catroid.neo3d.assets.Neo3DAssetManager;
import org.catrobat.catroid.neo3d.backend.INeo3DBackend;
import org.catrobat.catroid.neo3d.physics.INeo3DPhysicsBackend;
import org.catrobat.catroid.neo3d.physics.Neo3DNullPhysicsBackend;
import org.catrobat.catroid.neo3d.backend.MainThreadRenderDispatcher;
import org.catrobat.catroid.neo3d.backend.DirectRenderDispatcher;
import org.catrobat.catroid.neo3d.backend.Neo3DNullBackend;
import org.catrobat.catroid.neo3d.backend.RenderDispatcher;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Neo3DEngine {

    private static final String TAG = "Neo3D-V2";

    public enum BackendType {
        AUTO,
        FILAMENT,
        NULL
    }

    public enum CameraTouchMode {
        FIRST_PERSON,
        FREE,
        DISABLED
    }

    private final INeo3DBackend backend;
    private final INeo3DPhysicsBackend physicsBackend;
    private final RenderDispatcher dispatcher;
    private final Neo3DAssetManager assetManager = new Neo3DAssetManager();
    private final Map<String, Neo3DScene> scenes = new LinkedHashMap<>();
    private final Map<String, TouchLookState> touchLookByScene = new LinkedHashMap<>();
    private final Map<String, FollowState> followByScene = new LinkedHashMap<>();
    private final Map<String, RayState> raysByScene = new LinkedHashMap<>();
    private volatile boolean disposed;
    private String activeSceneId;

    private float fpsEma;
    private float frameMsEma;
    private long updateCount;
    private int viewWidth = 1;
    private int viewHeight = 1;

    Neo3DEngine(INeo3DBackend backend, INeo3DPhysicsBackend physicsBackend,
            RenderDispatcher dispatcher) {
        this.backend = backend;
        this.physicsBackend = physicsBackend;
        this.dispatcher = dispatcher;
    }

    public static Neo3DEngine create(Context context, BackendType type) {
        return create(context, type, null);
    }

    public static Neo3DEngine create(Context context, BackendType type,
            INeo3DPhysicsBackend physicsBackend) {
        INeo3DBackend renderBackend = null;
        if (type != BackendType.NULL) {
            INeo3DBackend filament = createFilamentBackend();
            if (filament == null) {
                Log.i(TAG, "Filament backend not included, falling back to Null backend");
            } else if (type == BackendType.AUTO && !filament.isAvailable()) {
                Log.i(TAG, "Filament not available, falling back to Null backend");
            } else {
                try {
                    return createWithBackend(filament, context, type != BackendType.NULL,
                            physicsBackend);
                } catch (Exception | LinkageError e) {
                    Log.e(TAG, "Filament backend failed, falling back to Null backend", e);
                    try {
                        filament.dispose();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        renderBackend = new Neo3DNullBackend();
        return createWithBackend(renderBackend, context, false, physicsBackend);
    }

    private static INeo3DBackend createFilamentBackend() {
        try {
            Class<?> type = Class.forName("org.catrobat.catroid.neo3d.backend.Neo3DFilamentBackend");
            return (INeo3DBackend) type.getDeclaredConstructor().newInstance();
        } catch (Throwable t) {
            return null;
        }
    }

    private static INeo3DPhysicsBackend createJoltBackend() {
        try {
            Class<?> type = Class.forName("org.catrobat.catroid.neo3d.physics.JoltPhysicsBackend");
            return (INeo3DPhysicsBackend) type.getDeclaredConstructor().newInstance();
        } catch (Throwable t) {
            return null;
        }
    }

    private static Neo3DEngine createWithBackend(INeo3DBackend backend, Context context,
            boolean enableJolt, INeo3DPhysicsBackend requestedPhysicsBackend) {
        backend.initialize(context);
        if (!backend.isInitialized()) {
            throw new IllegalStateException("Backend failed to initialize: " + backend.getName());
        }
        INeo3DPhysicsBackend selectedPhysicsBackend = requestedPhysicsBackend;
        if (selectedPhysicsBackend == null && enableJolt) {
            INeo3DPhysicsBackend jolt = createJoltBackend();
            if (jolt != null && jolt.initialize()) {
                selectedPhysicsBackend = jolt;
            } else {
                Log.w(TAG, "Jolt unavailable, Neo3D physics disabled");
            }
        }
        if (selectedPhysicsBackend == null) {
            selectedPhysicsBackend = new Neo3DNullPhysicsBackend();
        }
        if (!selectedPhysicsBackend.isInitialized()
                && !selectedPhysicsBackend.initialize()) {
            selectedPhysicsBackend = new Neo3DNullPhysicsBackend();
            selectedPhysicsBackend.initialize();
        }
        RenderDispatcher dispatcher = backend.isFilament()
                ? new MainThreadRenderDispatcher()
                : new DirectRenderDispatcher();
        Neo3DEngine engine = new Neo3DEngine(backend, selectedPhysicsBackend, dispatcher);
        Log.i(TAG, "Neo3DEngine created with backend=" + backend.getName()
                + " physics=" + selectedPhysicsBackend.getName());
        return engine;
    }

    public INeo3DBackend getBackend() {
        return backend;
    }

    public INeo3DPhysicsBackend getPhysicsBackend() {
        return physicsBackend;
    }

    public int getLoadedModelCount() {
        return backend.getLoadedModelCount();
    }

    public Neo3DAssetManager getAssetManager() {
        return assetManager;
    }

    public synchronized Neo3DScene createScene(String name) {
        checkAlive();
        Neo3DScene scene = new Neo3DScene(name);
        scenes.put(scene.getId(), scene);
        physicsBackend.registerScene(scene.getId());
        dispatchToBackend(() -> {
            backend.loadScene(scene);
            backend.applySkybox(scene.getId(), scene.getSkybox());
        });
        activeSceneId = scene.getId();
        return scene;
    }

    public synchronized Neo3DScene registerScene(Neo3DScene scene) {
        checkAlive();
        scenes.put(scene.getId(), scene);
        physicsBackend.registerScene(scene.getId());
        for (Neo3DGameObject obj : scene.getAllObjects()) {
            syncPhysicsObject(scene.getId(), obj);
        }
        dispatchToBackend(() -> {
            backend.loadScene(scene);
            backend.applySkybox(scene.getId(), scene.getSkybox());
            for (Neo3DGameObject obj : scene.getAllObjects()) {
                if (obj.getModelPath() != null) {
                    onModelPathAssigned(scene, obj);
                }
            }
        });
        activeSceneId = scene.getId();
        return scene;
    }

    public synchronized boolean deleteScene(String sceneId) {
        Neo3DScene scene = scenes.remove(sceneId);
        if (scene == null) {
            return false;
        }
        touchLookByScene.remove(sceneId);
        followByScene.remove(sceneId);
        raysByScene.remove(sceneId);
        physicsBackend.unregisterScene(sceneId);
        for (Neo3DGameObject obj : scene.getAllObjects()) {
            releaseObjectAssets(obj);
        }
        dispatchToBackend(() -> backend.unloadScene(sceneId));
        if (sceneId.equals(activeSceneId)) {
            activeSceneId = null;
        }
        return true;
    }

    public Neo3DScene getScene(String sceneId) {
        return scenes.get(sceneId);
    }

    public String getActiveSceneId() {
        return activeSceneId;
    }

    public Collection<Neo3DScene> getAllScenes() {
        return Collections.unmodifiableCollection(scenes.values());
    }

    public Neo3DGameObject createObject(String sceneId, String name) {
        Neo3DScene scene = requireScene(sceneId);
        String baseName = name == null || name.isEmpty() ? "object" : name;
        String uniqueName = baseName;
        int counter = 2;
        while (scene.findByName(uniqueName) != null) {
            uniqueName = baseName + " (" + counter + ")";
            counter++;
        }
        Neo3DGameObject obj = scene.createObject(uniqueName);
        syncPhysicsObject(sceneId, obj);
        dispatchToBackend(() -> backend.syncObject(sceneId, obj));
        Log.i(TAG, "created object '" + uniqueName + "'");
        return obj;
    }

    public boolean removeObject(String sceneId, String objectId) {
        Neo3DScene scene = scenes.get(sceneId);
        if (scene == null) {
            return false;
        }
        Neo3DGameObject obj = scene.getObject(objectId);
        if (obj == null) {
            return false;
        }
        releaseObjectAssets(obj);
        try {
            physicsBackend.removeObject(sceneId, objectId);
        } catch (Throwable t) {
            Log.e(TAG, "removeObject: physics failed", t);
        }
        dispatchToBackend(() -> backend.removeObject(sceneId, objectId));
        return scene.removeObject(objectId);
    }

    public void syncObject(String sceneId, String objectId) {
        syncObjectInternal(sceneId, objectId, true);
    }

    public void syncObjectTransform(String sceneId, String objectId) {
        syncObjectInternal(sceneId, objectId, false);
    }

    private void syncObjectInternal(String sceneId, String objectId, boolean full) {
        Neo3DScene scene = requireScene(sceneId);
        Neo3DGameObject obj = scene.getObject(objectId);
        if (obj != null) {
            syncPhysicsObject(sceneId, obj);
            try {
                physicsBackend.setObjectTransform(sceneId, obj);
            } catch (Throwable t) {
                Log.e(TAG, "syncObject: physics transform failed", t);
            }
            dispatchToBackend(() -> {
                if (full) {
                    backend.syncObject(sceneId, obj);
                } else {
                    backend.syncObjectTransform(sceneId, obj);
                }
            });
        }
    }

    private void syncPhysicsObject(String sceneId, Neo3DGameObject obj) {
        try {
            physicsBackend.syncObject(sceneId, obj);
        } catch (Throwable t) {
            Log.e(TAG, "syncPhysicsObject failed", t);
        }
    }

    public void syncScene(String sceneId) {
        Neo3DScene scene = requireScene(sceneId);
        for (Neo3DGameObject obj : scene.getAllObjects()) {
            syncPhysicsObject(sceneId, obj);
        }
        dispatchToBackend(() -> {
            backend.applySkybox(sceneId, scene.getSkybox());
            for (Neo3DGameObject obj : scene.getAllObjects()) {
                backend.syncObject(sceneId, obj);
            }
        });
    }

    public void setObjectModelBytes(String sceneId, String objectId, String assetKey,
            byte[] glbBytes) {
        setObjectModelBytes(sceneId, objectId, assetKey, glbBytes, Collections.emptyMap());
    }

    public void setObjectModelBytes(String sceneId, String objectId, String assetKey,
            byte[] glbBytes, Map<String, byte[]> resources) {
        Neo3DScene scene = requireScene(sceneId);
        Neo3DGameObject obj = scene.getObject(objectId);
        if (obj == null) {
            return;
        }
        if (glbBytes != null && !Neo3DAssetManager.isModelWithinBudget(glbBytes)) {
            Log.w(TAG, "Model exceeds Neo3D limits (128 MiB or 2000000 triangles): " + assetKey);
            return;
        }
        releaseObjectAssets(obj);
        if (glbBytes == null) {
            obj.setModelPath(null);
            syncPhysicsObject(sceneId, obj);
            dispatchToBackend(() -> backend.syncObject(sceneId, obj));
            return;
        }
        long startMs = System.currentTimeMillis();
        assetManager.acquire(Neo3DAssetManager.AssetKind.MODEL, assetKey, 0, glbBytes.length);
        long loadMs = System.currentTimeMillis() - startMs;
        obj.setModelPath(assetKey);
        syncPhysicsObject(sceneId, obj);
        if (Neo3DAssetManager.hasUnsupportedGlbExtension(glbBytes)) {
            Log.w(TAG, "Model " + assetKey + " uses unsupported glTF extensions "
                    + "(draco/meshopt/basis); backend will try anyway, took " + loadMs + "ms");
        }
        dispatchToBackend(() -> backend.loadModelBytes(sceneId, objectId, glbBytes, assetKey,
                resources == null ? Collections.emptyMap() : resources));
    }

    private void onModelPathAssigned(Neo3DScene scene, Neo3DGameObject obj) {
        if (obj.getModelPath() != null) {
            assetManager.acquire(Neo3DAssetManager.AssetKind.MODEL, obj.getModelPath(), 0, 0);
        }
    }

    private void releaseObjectAssets(Neo3DGameObject obj) {
        if (obj.getModelPath() != null) {
            assetManager.release(obj.getModelPath());
        }
    }

    public float update(String sceneId, float deltaSec, long frameTimeNanos) {
        checkAlive();
        Neo3DScene scene = scenes.get(sceneId);
        if (scene != null) {
            for (Neo3DGameObject obj : scene.getAllObjects()) {
                if (obj.getAnimationState() != null) {
                    obj.getAnimationState().tick(deltaSec);
                }
            }
            dispatchToBackend(() -> backend.tickAnimations(sceneId, deltaSec));
            applyPhysicsPoses(sceneId, scene, deltaSec);
            applyCameraFollow(sceneId, scene);
        }
        if (backend.isFilament() && backend.getLoadedModelCount() == 0) {
            return 0f;
        }
        dispatchToBackend(() -> backend.renderFrame(deltaSec, frameTimeNanos));
        float frameMs = backend.getLastFrameMs();
        updateCount++;
        if (deltaSec > 0f) {
            float fps = 1f / deltaSec;
            fpsEma = updateCount == 1 ? fps : fpsEma * 0.95f + fps * 0.05f;
        }
        frameMsEma = updateCount == 1 ? frameMs : frameMsEma * 0.95f + frameMs * 0.05f;
        return frameMs;
    }

    private void applyPhysicsPoses(String sceneId, Neo3DScene scene, float deltaSec) {
        List<Neo3DPhysicsPose> poses;
        try {
            poses = physicsBackend.update(sceneId, deltaSec);
        } catch (Throwable t) {
            Log.e(TAG, "applyPhysicsPoses: update failed", t);
            return;
        }
        if (poses == null || poses.isEmpty()) {
            return;
        }
        final List<Neo3DPhysicsPose> applied = new java.util.ArrayList<>();
        for (Neo3DPhysicsPose pose : poses) {
            if (pose == null) {
                continue;
            }
            Neo3DGameObject obj = scene.getObject(pose.getObjectId());
            if (obj == null) {
                continue;
            }
            float[] position = pose.getPosition();
            float[] rotation = pose.getRotation();
            obj.getTransform().setPosition(position[0], position[1], position[2]);
            obj.getTransform().setQuaternion(rotation[0], rotation[1], rotation[2],
                    rotation[3]);
            applied.add(pose);
        }
        if (!applied.isEmpty()) {
            dispatchToBackend(() -> {
                for (Neo3DPhysicsPose pose : applied) {
                    Neo3DGameObject obj = scene.getObject(pose.getObjectId());
                    if (obj != null) {
                        backend.syncObjectTransform(sceneId, obj);
                    }
                }
            });
        }
    }

    public float getFpsEma() {
        return fpsEma;
    }

    public float getFrameMsEma() {
        return frameMsEma;
    }

    public long getUpdateCount() {
        return updateCount;
    }

    public void resize(int width, int height) {
        viewWidth = Math.max(1, width);
        viewHeight = Math.max(1, height);
        dispatchToBackend(() -> backend.resize(width, height));
    }

    public String pickObject(String sceneId, float touchX, float touchY) {
        Neo3DScene scene = scenes.get(sceneId);
        if (scene == null) {
            return null;
        }
        Neo3DGameObject cameraObject = findMainCameraObject(scene);
        return Neo3DPicker.pickObject(scene, cameraObject, viewWidth, viewHeight, touchX,
                touchY);
    }

    public void setCameraTouchLook(String sceneId, int mode, float sensitivity,
            float minPitchDeg, float maxPitchDeg) {
        if (Float.isNaN(sensitivity) || Float.isInfinite(sensitivity)) {
            sensitivity = 0.3f;
        }
        if (Float.isNaN(minPitchDeg) || Float.isInfinite(minPitchDeg)) {
            minPitchDeg = -60f;
        }
        if (Float.isNaN(maxPitchDeg) || Float.isInfinite(maxPitchDeg)) {
            maxPitchDeg = 60f;
        }
        TouchLookState state = touchLookByScene.get(sceneId);
        if (state == null) {
            state = new TouchLookState();
            touchLookByScene.put(sceneId, state);
        }
        CameraTouchMode[] modes = CameraTouchMode.values();
        state.mode = mode >= 0 && mode < modes.length
                ? modes[mode] : CameraTouchMode.FIRST_PERSON;
        state.sensitivity = sensitivity;
        float lowerPitch = Math.max(-89f, Math.min(minPitchDeg, maxPitchDeg));
        float upperPitch = Math.min(89f, Math.max(minPitchDeg, maxPitchDeg));
        state.minPitchDeg = lowerPitch;
        state.maxPitchDeg = upperPitch;
        state.hasPose = false;
    }

    public boolean dragCameraLook(String sceneId, float dxPixels, float dyPixels) {
        if (Float.isNaN(dxPixels) || Float.isNaN(dyPixels)
                || Float.isInfinite(dxPixels) || Float.isInfinite(dyPixels)) {
            return false;
        }
        TouchLookState state = touchLookByScene.get(sceneId);
        Neo3DScene scene = scenes.get(sceneId);
        if (state == null || state.mode == CameraTouchMode.DISABLED || scene == null) {
            return false;
        }
        Neo3DGameObject cameraObject = findMainCameraObject(scene);
        if (cameraObject == null) {
            return false;
        }
        cameraObject.getCamera().setUseTransformOrientation(true);
        float[] euler = new float[3];
        if (!state.hasPose) {
            cameraObject.getTransform().getEulerDeg(euler);
            state.yawDeg = euler[0];
            state.pitchDeg = euler[1];
            state.hasPose = true;
        }
        state.yawDeg -= dxPixels * state.sensitivity;
        state.pitchDeg -= dyPixels * state.sensitivity;
        if (state.mode == CameraTouchMode.FIRST_PERSON) {
            state.pitchDeg = Math.max(state.minPitchDeg,
                    Math.min(state.maxPitchDeg, state.pitchDeg));
        }
        state.yawDeg = normalizeAngle(state.yawDeg);
        state.pitchDeg = normalizeAngle(state.pitchDeg);
        cameraObject.getTransform().getEulerDeg(euler);
        cameraObject.getTransform().setRotationEulerDeg(state.yawDeg, state.pitchDeg, euler[2]);
        syncObjectTransform(sceneId, cameraObject.getId());
        return true;
    }

    private static float normalizeAngle(float degrees) {
        float normalized = degrees % 360f;
        if (normalized > 180f) {
            normalized -= 360f;
        } else if (normalized < -180f) {
            normalized += 360f;
        }
        return normalized;
    }

    public void setCameraFollow(String sceneId, String targetName, float offX, float offY,
            float offZ, boolean lookAt) {
        if (targetName == null || targetName.isEmpty()) {
            followByScene.remove(sceneId);
            return;
        }
        FollowState state = followByScene.get(sceneId);
        if (state == null) {
            state = new FollowState();
            followByScene.put(sceneId, state);
        }
        state.targetName = targetName;
        state.offX = offX;
        state.offY = offY;
        state.offZ = offZ;
        state.lookAt = lookAt;
    }

    public void clearCameraFollow(String sceneId) {
        followByScene.remove(sceneId);
    }

    public boolean pointMainCameraAt(String sceneId, String targetName) {
        Neo3DScene scene = scenes.get(sceneId);
        if (scene == null || targetName == null || targetName.isEmpty()) {
            return false;
        }
        Neo3DGameObject cameraObject = findMainCameraObject(scene);
        Neo3DGameObject target = scene.findByName(targetName);
        if (cameraObject == null || target == null) {
            return false;
        }
        float[] eye = new float[3];
        float[] aim = new float[3];
        worldPosition(cameraObject, eye);
        worldPosition(target, aim);
        float[] yawPitch = Neo3DMath.yawPitchToTarget(eye, aim);
        float[] euler = new float[3];
        cameraObject.getTransform().getEulerDeg(euler);
        cameraObject.getTransform().setRotationEulerDeg(yawPitch[0], yawPitch[1], euler[2]);
        cameraObject.getCamera().setUseTransformOrientation(true);
        syncObjectTransform(sceneId, cameraObject.getId());
        return true;
    }

    public boolean moveObjectForward(String sceneId, String objectId, float distance) {
        if (Float.isNaN(distance) || Float.isInfinite(distance)) {
            return false;
        }
        Neo3DScene scene = scenes.get(sceneId);
        Neo3DGameObject obj = scene == null ? null : scene.getObject(objectId);
        if (obj == null) {
            return false;
        }
        float[] world = new float[16];
        obj.getTransform().getWorldMatrix(world);
        float[] pos = new float[3];
        obj.getTransform().getPosition(pos);
        obj.getTransform().setPosition(pos[0] - world[8] * distance,
                pos[1] - world[9] * distance, pos[2] - world[10] * distance);
        syncObjectTransform(sceneId, objectId);
        return true;
    }

    public boolean turnObjectToward(String sceneId, String objectId, String targetName) {
        Neo3DScene scene = scenes.get(sceneId);
        Neo3DGameObject obj = scene == null ? null : scene.getObject(objectId);
        Neo3DGameObject target = scene == null || targetName == null ? null
                : scene.findByName(targetName);
        if (obj == null || target == null) {
            return false;
        }
        float[] eye = new float[3];
        float[] aim = new float[3];
        worldPosition(obj, eye);
        worldPosition(target, aim);
        float[] yawPitch = Neo3DMath.yawPitchToTarget(eye, aim);
        float[] euler = new float[3];
        obj.getTransform().getEulerDeg(euler);
        obj.getTransform().setRotationEulerDeg(yawPitch[0], yawPitch[1], euler[2]);
        syncObjectTransform(sceneId, objectId);
        return true;
    }

    public void setObjectScale(String sceneId, String objectId, float x, float y, float z) {
        Neo3DScene scene = scenes.get(sceneId);
        Neo3DGameObject obj = scene == null ? null : scene.getObject(objectId);
        if (obj == null) {
            return;
        }
        obj.getTransform().setScale(x, y, z);
        syncObjectTransform(sceneId, objectId);
        Log.i(TAG, "scale applied: '" + obj.getName() + "' -> " + x + "," + y + "," + z);
    }

    public String renameObject(String sceneId, String objectId, String newName) {
        Neo3DScene scene = scenes.get(sceneId);
        Neo3DGameObject obj = scene == null ? null : scene.getObject(objectId);
        if (obj == null || newName == null || newName.isEmpty()) {
            return null;
        }
        if (newName.equals(obj.getName())) {
            return newName;
        }
        String uniqueName = newName;
        int counter = 2;
        while (scene.findByName(uniqueName) != null) {
            uniqueName = newName + " (" + counter + ")";
            counter++;
        }
        obj.setName(uniqueName);
        syncObject(sceneId, objectId);
        Log.i(TAG, "renamed object to '" + uniqueName + "'");
        return uniqueName;
    }

    public String getObjectParentName(String sceneId, String objectId) {
        Neo3DScene scene = scenes.get(sceneId);
        Neo3DGameObject obj = scene == null ? null : scene.getObject(objectId);
        if (obj == null) {
            return "";
        }
        Neo3DTransform parent = obj.getTransform().getParent();
        if (parent == null || parent.getOwner() == null) {
            return "";
        }
        String name = parent.getOwner().getName();
        return name == null ? "" : name;
    }

    public boolean copyObjectPosition(String sceneId, String objectId, String sourceName) {
        Neo3DScene scene = scenes.get(sceneId);
        Neo3DGameObject obj = scene == null ? null : scene.getObject(objectId);
        Neo3DGameObject source = scene == null || sourceName == null ? null
                : scene.findByName(sourceName);
        if (obj == null || source == null) {
            return false;
        }
        float[] pos = new float[3];
        source.getTransform().getPosition(pos);
        obj.getTransform().setPosition(pos[0], pos[1], pos[2]);
        syncObjectTransform(sceneId, objectId);
        return true;
    }

    public boolean setObjectPositionToCamera(String sceneId, String objectId) {
        Neo3DScene scene = scenes.get(sceneId);
        Neo3DGameObject obj = scene == null ? null : scene.getObject(objectId);
        Neo3DGameObject cameraObject = scene == null ? null : findMainCameraObject(scene);
        if (obj == null || cameraObject == null) {
            return false;
        }
        float[] pos = new float[3];
        cameraObject.getTransform().getPosition(pos);
        obj.getTransform().setPosition(pos[0], pos[1], pos[2]);
        syncObjectTransform(sceneId, objectId);
        return true;
    }

    public boolean setCameraPositionToObject(String sceneId, String targetName) {
        Neo3DScene scene = scenes.get(sceneId);
        Neo3DGameObject cameraObject = scene == null ? null : findMainCameraObject(scene);
        Neo3DGameObject target = scene == null || targetName == null ? null
                : scene.findByName(targetName);
        if (cameraObject == null || target == null) {
            return false;
        }
        float[] pos = new float[3];
        target.getTransform().getPosition(pos);
        cameraObject.getTransform().setPosition(pos[0], pos[1], pos[2]);
        syncObjectTransform(sceneId, cameraObject.getId());
        return true;
    }

    public boolean turnObjectToCamera(String sceneId, String objectId) {
        Neo3DScene scene = scenes.get(sceneId);
        Neo3DGameObject obj = scene == null ? null : scene.getObject(objectId);
        Neo3DGameObject cameraObject = scene == null ? null : findMainCameraObject(scene);
        if (obj == null || cameraObject == null) {
            return false;
        }
        float[] eye = new float[3];
        float[] aim = new float[3];
        worldPosition(obj, eye);
        worldPosition(cameraObject, aim);
        float[] yawPitch = Neo3DMath.yawPitchToTarget(eye, aim);
        float[] euler = new float[3];
        obj.getTransform().getEulerDeg(euler);
        obj.getTransform().setRotationEulerDeg(yawPitch[0], yawPitch[1], euler[2]);
        syncObjectTransform(sceneId, objectId);
        return true;
    }

    public boolean setObjectVisible(String sceneId, String objectId, boolean visible) {
        Neo3DScene scene = scenes.get(sceneId);
        Neo3DGameObject obj = scene == null ? null : scene.getObject(objectId);
        if (obj == null) {
            return false;
        }
        obj.setVisible(visible);
        syncObject(sceneId, objectId);
        Log.i(TAG, "visibility applied: '" + obj.getName() + "' -> "
                + (visible ? "visible" : "hidden"));
        return true;
    }

    public int clearObjects(String sceneId) {
        Neo3DScene scene = scenes.get(sceneId);
        if (scene == null) {
            return 0;
        }
        int removed = 0;
        for (Neo3DGameObject obj : new java.util.ArrayList<>(scene.getAllObjects())) {
            if (obj.getCamera() != null && obj.getCamera().isMainCamera()) {
                continue;
            }
            if (removeObject(sceneId, obj.getId())) {
                removed++;
            }
        }
        return removed;
    }

    private void applyCameraFollow(String sceneId, Neo3DScene scene) {
        FollowState state = followByScene.get(sceneId);
        if (state == null) {
            return;
        }
        Neo3DGameObject cameraObject = findMainCameraObject(scene);
        Neo3DGameObject target = scene.findByName(state.targetName);
        if (cameraObject == null || target == null) {
            return;
        }
        float[] targetPos = new float[3];
        worldPosition(target, targetPos);
        cameraObject.getTransform().setPosition(targetPos[0] + state.offX,
                targetPos[1] + state.offY, targetPos[2] + state.offZ);
        if (state.lookAt) {
            float[] eye = new float[3];
            worldPosition(cameraObject, eye);
            float[] yawPitch = Neo3DMath.yawPitchToTarget(eye, targetPos);
            float[] euler = new float[3];
            cameraObject.getTransform().getEulerDeg(euler);
            cameraObject.getTransform().setRotationEulerDeg(yawPitch[0], yawPitch[1], euler[2]);
            cameraObject.getCamera().setUseTransformOrientation(true);
        }
        syncObjectTransform(sceneId, cameraObject.getId());
    }

    private static void worldPosition(Neo3DGameObject obj, float[] out) {
        obj.getTransform().getWorldPosition(out);
    }

    public void setRay(String sceneId, String rayName, String fromName, String towardName,
            float distance, int maxHits) {
        if (rayName == null || rayName.isEmpty()) {
            return;
        }
        Neo3DScene scene = scenes.get(sceneId);
        if (scene == null) {
            return;
        }
        RayState state = raysByScene.get(sceneId);
        if (state == null) {
            state = new RayState();
            raysByScene.put(sceneId, state);
        }
        state.defs.put(rayName, new RayDef(fromName, towardName, distance, maxHits));
    }

    public void clearRay(String sceneId, String rayName) {
        RayState state = raysByScene.get(sceneId);
        if (state == null) {
            return;
        }
        if (rayName == null || rayName.isEmpty()) {
            state.defs.clear();
            state.lastHits.clear();
        } else {
            state.defs.remove(rayName);
            state.lastHits.remove(rayName);
        }
    }

    public java.util.List<Neo3DRaycaster.Hit> castRay(String sceneId, String rayName) {
        RayState state = raysByScene.get(sceneId);
        Neo3DScene scene = scenes.get(sceneId);
        java.util.List<Neo3DRaycaster.Hit> empty = java.util.Collections.emptyList();
        if (state == null || scene == null || rayName == null) {
            return empty;
        }
        RayDef def = state.defs.get(rayName);
        if (def == null) {
            return empty;
        }
        Neo3DGameObject from = def.fromName == null ? null : scene.findByName(def.fromName);
        Neo3DGameObject toward = def.towardName == null ? null
                : scene.findByName(def.towardName);
        if (from == null || toward == null || from == toward) {
            state.lastHits.put(rayName, empty);
            return empty;
        }
        float[] origin = new float[3];
        float[] aim = new float[3];
        from.getTransform().getPosition(origin);
        toward.getTransform().getPosition(aim);
        java.util.List<Neo3DRaycaster.Hit> hits = new java.util.ArrayList<>();
        if (def.maxHits > 0 && def.distance > 0f) {
            float dx = aim[0] - origin[0];
            float dy = aim[1] - origin[1];
            float dz = aim[2] - origin[2];
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len >= 1e-8f && !Float.isNaN(len) && !Float.isInfinite(len)) {
                float nx = dx / len;
                float ny = dy / len;
                float nz = dz / len;
                float[] pos = new float[3];
                float[] scale = new float[3];
                for (Neo3DGameObject obj : scene.getAllObjects()) {
                    if (obj == null || obj == from || !obj.isActive() || !obj.isVisible()) {
                        continue;
                    }
                    obj.getTransform().getPosition(pos);
                    obj.getTransform().getScale(scale);
                    float radius = Neo3DRaycaster.boundingRadius(scale[0], scale[1], scale[2]);
                    String name = obj.getName();
                    if (name == null || radius <= 0f) {
                        continue;
                    }
                    float cx = pos[0] - origin[0];
                    float cy = pos[1] - origin[1];
                    float cz = pos[2] - origin[2];
                    float t = cx * nx + cy * ny + cz * nz;
                    if (t < 0f || t > def.distance) {
                        continue;
                    }
                    float d2 = cx * cx + cy * cy + cz * cz - t * t;
                    float r2 = radius * radius;
                    if (d2 > r2) {
                        continue;
                    }
                    float hitDist = t - (float) Math.sqrt(Math.max(0f, r2 - d2));
                    if (hitDist < 0f || hitDist > def.distance) {
                        continue;
                    }
                    hits.add(new Neo3DRaycaster.Hit(name, hitDist, origin[0] + nx * hitDist,
                            origin[1] + ny * hitDist, origin[2] + nz * hitDist));
                }
                java.util.Collections.sort(hits,
                        new java.util.Comparator<Neo3DRaycaster.Hit>() {
                            @Override
                            public int compare(Neo3DRaycaster.Hit a, Neo3DRaycaster.Hit b) {
                                return Float.compare(a.distance, b.distance);
                            }
                        });
                if (hits.size() > def.maxHits) {
                    hits = new java.util.ArrayList<>(hits.subList(0, def.maxHits));
                }
            }
        }
        state.lastHits.put(rayName, hits);
        return hits;
    }

    public java.util.List<Neo3DRaycaster.Hit> getRayHits(String sceneId, String rayName) {
        RayState state = raysByScene.get(sceneId);
        if (state == null || rayName == null) {
            return java.util.Collections.emptyList();
        }
        java.util.List<Neo3DRaycaster.Hit> hits = state.lastHits.get(rayName);
        return hits == null ? java.util.Collections.<Neo3DRaycaster.Hit>emptyList() : hits;
    }

    private Neo3DGameObject findMainCameraObject(Neo3DScene scene) {
        for (Neo3DGameObject obj : scene.getAllObjects()) {
            if (obj.getCamera() != null && obj.getCamera().isMainCamera() && obj.isActive()) {
                return obj;
            }
        }
        return null;
    }

    public void attachSurfaceView(SurfaceView view) {
        dispatchToBackend(() -> backend.attachSurfaceView(view));
    }

    public void detachSurfaceView() {
        dispatchToBackend(() -> backend.detachSurfaceView());
    }

    public void onResume() {
        dispatchToBackend(() -> backend.onResume());
    }

    public void onPause() {
        dispatchToBackend(() -> backend.onPause());
    }

    public synchronized void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        dispatcher.cancelPending();
        try {
            for (String sceneId : new java.util.ArrayList<>(scenes.keySet())) {
                deleteScene(sceneId);
            }
        } catch (Throwable t) {
            Log.e(TAG, "dispose: deleteScenes failed", t);
        }
        dispatcher.dispatch(() -> {
            try {
                backend.dispose();
            } catch (Throwable t) {
                Log.e(TAG, "dispose: backend failed", t);
            }
        });
        try {
            physicsBackend.dispose();
        } catch (Throwable t) {
            Log.e(TAG, "dispose: physics failed", t);
        }
        Log.i(TAG, "Neo3DEngine disposed");
    }

    public boolean isDisposed() {
        return disposed;
    }

    private void dispatchToBackend(Runnable command) {
        if (disposed) {
            return;
        }
        // A GL thread can enqueue a command just as the activity closes on the main thread.
        dispatcher.dispatch(() -> {
            if (disposed || !backend.isInitialized()) {
                return;
            }
            command.run();
        });
    }

    private Neo3DScene requireScene(String sceneId) {
        checkAlive();
        Neo3DScene scene = scenes.get(sceneId);
        if (scene == null) {
            throw new IllegalArgumentException("Unknown scene: " + sceneId);
        }
        return scene;
    }

    private static final class RayDef {
        private final String fromName;
        private final String towardName;
        private final float distance;
        private final int maxHits;

        private RayDef(String fromName, String towardName, float distance, int maxHits) {
            this.fromName = fromName;
            this.towardName = towardName;
            this.distance = distance <= 0f || Float.isNaN(distance)
                    || Float.isInfinite(distance) ? 200f : distance;
            this.maxHits = maxHits <= 0 ? 1 : Math.min(maxHits, 50);
        }
    }

    private static final class RayState {
        private final Map<String, RayDef> defs = new LinkedHashMap<>();
        private final Map<String, java.util.List<Neo3DRaycaster.Hit>> lastHits =
                new LinkedHashMap<>();
    }

    private static final class FollowState {
        private String targetName = "";
        private float offX;
        private float offY;
        private float offZ;
        private boolean lookAt;
    }

    private static final class TouchLookState {
        private CameraTouchMode mode = CameraTouchMode.FIRST_PERSON;
        private float sensitivity = 0.3f;
        private float minPitchDeg = -60f;
        private float maxPitchDeg = 60f;
        private float yawDeg;
        private float pitchDeg;
        private boolean hasPose;
    }

    private void checkAlive() {
        if (disposed) {
            throw new IllegalStateException("Neo3DEngine already disposed");
        }
    }
}
