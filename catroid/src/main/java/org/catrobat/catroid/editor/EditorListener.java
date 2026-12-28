package org.catrobat.catroid.editor;

import android.content.Context;
import android.view.View;
import android.view.inputmethod.InputMethodManager;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder;
import com.badlogic.gdx.input.GestureDetector;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.physics.bullet.DebugDrawer;

import org.catrobat.catroid.raptor.AudioComponent;
import org.catrobat.catroid.raptor.CameraComponent;
import org.catrobat.catroid.raptor.ColliderShapeData;
import org.catrobat.catroid.raptor.GameObject;
import org.catrobat.catroid.raptor.KeyframeComponent;
import org.catrobat.catroid.raptor.KeyframeData;
import org.catrobat.catroid.raptor.PhysicsComponent;
import org.catrobat.catroid.raptor.SceneData;
import org.catrobat.catroid.raptor.SceneManager;
import org.catrobat.catroid.raptor.ThreeDManager;

import java.util.Map;

public class EditorListener extends ApplicationAdapter {

    private final EditorActivity activity;
    private ThreeDManager threeDManager;
    private SceneManager sceneManager;
    private GestureDetector gestureDetector;
    private EditorCameraController cameraController;

    private Gizmo gizmo;
    private ModelBatch gizmoBatch;
    private boolean showColliders = false;

    private Model keyframeProxyModel;
    private Model audioProxyModel;
    private final ColliderShapeData audioRadius = new ColliderShapeData();
    private final Matrix4 audioTransform = new Matrix4();
    private final Vector3 keyframeStart = new Vector3();
    private final Vector3 keyframeEnd = new Vector3();
    private ModelInstance keyframeProxyInstance;
    private ModelBatch debugBatch;

    private boolean isPcMode = false;
    private boolean readyDispatched = false;
    private int engineResetRetries = 0;
    private boolean disposed;

    public EditorListener(EditorActivity activity) {
        this.activity = activity;
    }

    public void setPcMode(boolean isPcMode) {
        this.isPcMode = isPcMode;
        if (cameraController != null) {
            cameraController.isPcMode = isPcMode;
        }
    }

    @Override
    public void create() {
        resetEngine();

        debugBatch = new ModelBatch();

        ModelBuilder modelBuilder = new ModelBuilder();



        Material cyanMaterial = new Material(ColorAttribute.createDiffuse(Color.CYAN));
        long usage = VertexAttributes.Usage.Position | VertexAttributes.Usage.Normal;
        float size = 1f;
        int divisions = 4;

        modelBuilder.begin();


        modelBuilder.part("top", GL20.GL_TRIANGLES, usage, cyanMaterial)
                .cone(size, size, size, divisions);


        Matrix4 transform = new Matrix4().setToTranslation(0, -size, 0).rotate(Vector3.X, 180);
        com.badlogic.gdx.graphics.g3d.utils.MeshPartBuilder prt = modelBuilder.part("bottom", GL20.GL_TRIANGLES, usage, cyanMaterial);
        prt.setVertexTransform(transform);
        prt.cone(size, size, size, divisions);

        keyframeProxyModel = modelBuilder.end();

        keyframeProxyInstance = new ModelInstance(keyframeProxyModel);
        audioProxyModel = modelBuilder.createSphere(0.25f, 0.25f, 0.25f, 8, 8,
                new Material(ColorAttribute.createDiffuse(Color.ORANGE)), usage);
        audioRadius.type = ColliderShapeData.ShapeType.SPHERE;
    }

    @Override
    public void resize(int width, int height) {
        if (threeDManager != null && !threeDManager.isDisposed()) {
            threeDManager.resize(width, height);
        }
        super.resize(width, height);
    }

    public void resetEngine() {
        resetWithScene(null, new ThreeDManager.SceneSettings());
    }

    public void resetEngine(FileHandle sceneToLoad) {
        resetEngine(sceneToLoad, null);
    }

    public ThreeDManager getThreeDManager() {
        return threeDManager;
    }

    public void resetEngine(FileHandle sceneToLoad, ThreeDManager.SceneSettings settings) {
        Gdx.app.postRunnable(() -> {
            if (disposed) return;
            SceneData data = sceneToLoad == null ? null : SceneManager.readScene(sceneToLoad);
            if (sceneToLoad != null && data == null) {
                activity.runOnUiThread(activity::onSceneReadFailed);
                return;
            }
            resetWithScene(data, settings != null ? settings : data == null ? null : data.renderSettings);
        });
    }

    public void changeSettings(ThreeDManager.SceneSettings settings) {
        Gdx.app.postRunnable(() -> {
            if (disposed || sceneManager == null || threeDManager.isDisposed()) return;
            SceneData data = sceneManager.getCurrentSceneData();
            data.renderSettings = settings;
            resetWithScene(data, settings);
        });
    }

    public void resetWithScene(SceneData data, ThreeDManager.SceneSettings settings) {
        Gdx.app.postRunnable(() -> {
            if (disposed) return;
            if (!ThreeDManager.isGraphicsContextUsable()) {
                if (engineResetRetries < 30) {
                    engineResetRetries++;
                    resetWithScene(data, settings);
                } else {
                    Gdx.app.error("EditorListener", "OpenGL context unusable, 3D engine reset abandoned");
                }
                return;
            }
            engineResetRetries = 0;
            if (threeDManager != null) {
                threeDManager.dispose();
            }
            if (gizmo != null) {
                gizmo.dispose();
            }
            if (gizmoBatch != null) {
                gizmoBatch.dispose();
                gizmoBatch = null;
            }

            threeDManager = new ThreeDManager();
            threeDManager.init(settings != null ? settings : new ThreeDManager.SceneSettings());
            if (!threeDManager.isInitialized() || threeDManager.isDisposed()) {
                activity.runOnUiThread(activity::onSceneReadFailed);
                return;
            }
            threeDManager.enableRealisticRendering(true);
            threeDManager.setSkyColor(0.1f, 0.2f, 0.3f);
            threeDManager.setEditorMode(true);
            sceneManager = new SceneManager(threeDManager);
            sceneManager.setEditorMode(true);
            if (data != null) sceneManager.queueScene(data);
            threeDManager.createGrid(100, 100);

            gizmoBatch = new ModelBatch();

            Camera editorCamera = threeDManager.getCamera();
            editorCamera.position.set(10, 10, 10);
            editorCamera.lookAt(0, 0, 0);

            cameraController = new EditorCameraController(editorCamera);
            cameraController.isPcMode = this.isPcMode;
            gizmo = new Gizmo(activity, sceneManager, editorCamera);

            setupInputProcessor();

            if (!readyDispatched) {
                readyDispatched = true;
                activity.onEditorReady(sceneManager, threeDManager);
            } else {
                activity.onEngineReset(sceneManager, threeDManager);
            }

            Gdx.app.log("EditorListener", "3D Engine has been reset.");
        });
    }

    public void onCameraMove(float vx, float vy, float vz) {
        EditorCameraController controller = cameraController;
        if (controller != null) Gdx.app.postRunnable(() -> controller.onCameraMove(vx, vy, vz));
    }

    private void setupInputProcessor() {
        gestureDetector = new GestureDetector(new GestureDetector.GestureAdapter() {
            @Override
            public boolean touchDown(float x, float y, int pointer, int button) {
                if (isPcMode && button != com.badlogic.gdx.Input.Buttons.LEFT) {
                    return false;
                }

                if (gizmo.isDragging()) {
                    return true;
                }

                if (gizmo.touchDown(threeDManager.getCamera().getPickRay(x, y))) {
                    cameraController.enabled = false;
                    return true;
                }
                cameraController.enabled = true;
                return cameraController.touchDown(x, y, pointer, button);
            }

            @Override
            public boolean pan(float x, float y, float deltaX, float deltaY) {
                if (gizmo.isDragging()) {
                    gizmo.touchDragged(threeDManager.getCamera().getPickRay(x, y));
                    return true;
                }
                return cameraController.pan(x, y, deltaX, deltaY);
            }

            @Override
            public boolean tap(float x, float y, int count, int button) {
                if (activity.getInspectorManager() == null) return false;
                if (gizmo.isDragging()) {
                    gizmo.touchUp();
                    cameraController.enabled = true;
                    return true;
                }

                Ray pickRay = threeDManager.getCamera().getPickRay(x, y);
                GameObject hitObject = sceneManager.getObjectByRaycast(pickRay);

                if (hitObject == null) {

                    ColliderShapeData currentCollider = activity.getInspectorManager().getSelectedCollider();
                    GameObject currentObject = gizmo.getSelectedObject();

                    if (currentCollider != null) {
                        activity.getInspectorManager().setSelectedCollider(null);
                        gizmo.setSelected(currentObject, null);
                        activity.onObjectSelected(currentObject, false);
                    } else {
                        gizmo.setSelected(null, null);
                        activity.onObjectSelected(null, false);
                    }
                } else {
                    activity.getInspectorManager().setSelectedCollider(null);
                    gizmo.setSelected(hitObject, null);
                    activity.onObjectSelected(hitObject, false);
                }
                return true;
            }

            @Override
            public boolean panStop(float x, float y, int pointer, int button) {
                if(gizmo.isDragging()) {
                    gizmo.touchUp();
                }
                cameraController.enabled = true;
                return true;
            }

            @Override
            public boolean pinch(Vector2 initialPointer1, Vector2 initialPointer2, Vector2 pointer1, Vector2 pointer2) {
                return cameraController.pinch(initialPointer1, initialPointer2, pointer1, pointer2);
            }

            @Override
            public boolean zoom(float initialDistance, float distance) {
                return cameraController.zoom(initialDistance, distance);
            }

            @Override
            public void pinchStop() {
                cameraController.pinchStop();
            }
        });
        InputAdapter pcInputAdapter = new InputAdapter() {
            @Override
            public boolean touchDown(int screenX, int screenY, int pointer, int button) {
                if (activity != null) {
                    activity.runOnUiThread(() -> {
                        View currentFocus = activity.getCurrentFocus();
                        if (currentFocus != null) {
                            currentFocus.clearFocus();

                            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                            imm.hideSoftInputFromWindow(currentFocus.getWindowToken(), 0);
                        }

                        View fragmentContainer = activity.findViewById(org.catrobat.catroid.R.id.fragment_container);
                        if (fragmentContainer != null) {
                            fragmentContainer.requestFocus();
                        }
                    });
                }

                return false;
            }

            @Override
            public boolean scrolled(float amountX, float amountY) {
                if (isPcMode && cameraController != null) {
                    cameraController.baseMoveSpeed -= amountY * 2.0f;
                    if (cameraController.baseMoveSpeed < 0.5f) cameraController.baseMoveSpeed = 0.5f;
                    if (cameraController.baseMoveSpeed > 50f) cameraController.baseMoveSpeed = 50f;
                    return true;
                }
                return false;
            }
        };

        InputMultiplexer multiplexer = new InputMultiplexer();
        multiplexer.addProcessor(pcInputAdapter);
        multiplexer.addProcessor(gestureDetector);

        Gdx.input.setInputProcessor(multiplexer);
    }

    public void onCameraAccelerate(boolean accelerate) {
        EditorCameraController controller = cameraController;
        if (controller != null) Gdx.app.postRunnable(() -> controller.onCameraAccelerate(accelerate));
    }


    public void setColliderVisibility(boolean visible) {
        this.showColliders = visible;
    }

    public void setCurrentTool(EditorTool tool) {
        if (Gdx.app == null) return;
        Gdx.app.postRunnable(() -> {
            if (disposed || gizmo == null || threeDManager.isDisposed()) return;
            if (gizmo.isDragging()) {
                gizmo.touchUp();
                cameraController.enabled = true;
            }
            gizmo.setCurrentTool(tool);
        });
    }

    @Override
    public void render() {
        if (disposed || threeDManager == null || !threeDManager.isInitialized() || threeDManager.isDisposed()
                || sceneManager == null || gizmo == null) return;
        Gdx.gl.glClearColor(0.5f, 0.5f, 0.5f, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        float delta = Gdx.graphics.getDeltaTime();

        if (cameraController != null) {
            cameraController.update(delta);
        }

        boolean wasLoading = sceneManager.isLoading();
        sceneManager.update(delta);
        if (wasLoading && !sceneManager.isLoading()) activity.runOnUiThread(activity::updateHierarchy);
        threeDManager.update(delta);
        threeDManager.render();

        renderKeyframeVisuals();

        DebugDrawer dd = threeDManager.getDebugDrawer();
        Map<String, GameObject> allObjects = sceneManager.getAllGameObjects();
        if (dd != null) {
            dd.begin(threeDManager.getCamera());

            for (GameObject go : allObjects.values()) {
                CameraComponent camComp = go.getComponent(CameraComponent.class);
                if (camComp != null && sceneManager.isObjectActiveInHierarchy(go)) {
                    threeDManager.renderCameraFrustum(go.transform.worldTransform, camComp.fieldOfView, camComp.farPlane);
                }
            }

            dd.end();
        }

        Map<String, ModelInstance> proxies = threeDManager.getEditorProxies();
        for (GameObject go : allObjects.values()) {
            if (go.hasComponent(AudioComponent.class) && !proxies.containsKey(go.id)) {
                proxies.put(go.id, new ModelInstance(audioProxyModel));
            }
        }
        if (!proxies.isEmpty()) {
            gizmoBatch.begin(threeDManager.getCamera());
            for (Map.Entry<String, ModelInstance> entry : proxies.entrySet()) {
                GameObject owner = allObjects.get(entry.getKey());
                if (sceneManager.isObjectActiveInHierarchy(owner)) {
                    ModelInstance proxyInstance = entry.getValue();
                    owner.transform.worldTransform.getTranslation(tempVec3);
                    proxyInstance.transform.set(tempVec3, owner.transform.worldTransform.getRotation(tmpRotation, true));
                    gizmoBatch.render(proxyInstance);
                }
            }
            gizmoBatch.end();
        }

        GameObject selectedObject = gizmo.getSelectedObject();
        AudioComponent audio = selectedObject == null ? null : selectedObject.getComponent(AudioComponent.class);
        if (audio != null && audio.is3D && audio.maxDistance > 0f && threeDManager.getWireframeBatch() != null) {
            audioRadius.radius = audio.maxDistance;
            audioTransform.setToTranslation(selectedObject.transform.worldTransform.getTranslation(tempVec3));
            ModelBatch batch = threeDManager.getWireframeBatch();
            batch.begin(threeDManager.getCamera());
            threeDManager.renderWireframeShape(batch, audioRadius, audioTransform, Color.ORANGE);
            batch.end();
        }

        if (showColliders && selectedObject != null && activity.getInspectorManager() != null
                && threeDManager.getWireframeBatch() != null) {
            PhysicsComponent physics = selectedObject.getComponent(PhysicsComponent.class);
            ModelInstance modelInstance = threeDManager.getModelInstance(selectedObject.id);

            if (physics != null && modelInstance != null && physics.colliders != null && !physics.colliders.isEmpty()) {
                ColliderShapeData selectedCollider = activity.getInspectorManager().getSelectedCollider();

                threeDManager.getWireframeBatch().begin(threeDManager.getCamera());

                for (ColliderShapeData colliderData : physics.colliders) {
                    Color color = (colliderData == selectedCollider) ? Color.YELLOW : Color.GREEN;
                    threeDManager.renderWireframeShape(threeDManager.getWireframeBatch(), colliderData, modelInstance.transform, color);
                }

                threeDManager.getWireframeBatch().end();
            }
        }

        if (gizmo != null) {
            gizmo.render(gizmoBatch);
        }
    }

    private final Vector3 tempVec3 = new Vector3();
    private final Quaternion tmpRotation = new Quaternion();

    public void resetCameraMotion() {
        if (cameraController != null) {
            Gdx.app.postRunnable(cameraController::resetMotion);
        }
    }

    private void renderKeyframeVisuals() {
        GameObject selectedObject = gizmo.getSelectedObject();
        if (selectedObject == null) return;
        KeyframeComponent anim = selectedObject.getComponent(KeyframeComponent.class);
        if (anim == null) return;
        GameObject parent = sceneManager.findGameObject(selectedObject.parentId);

        synchronized (anim.keyframes) {
            if (anim.keyframes.isEmpty()) {
                return;
            }


            debugBatch.begin(cameraController.camera);
            for (KeyframeData frame : anim.keyframes) {
                keyframeStart.set(frame.position);
                if (parent != null) keyframeStart.mul(parent.transform.worldTransform);
                keyframeProxyInstance.transform.setToTranslation(keyframeStart).scale(0.5f, 0.5f, 0.5f);
                debugBatch.render(keyframeProxyInstance);
            }
            debugBatch.end();


            DebugDrawer debugDrawer = threeDManager.getDebugDrawer();
            if (debugDrawer == null || anim.keyframes.size() < 2) {
                return;
            }

            tempVec3.set(1f, 1f, 1f);
            debugDrawer.begin(cameraController.camera);
            for (int i = 0; i < anim.keyframes.size() - 1; i++) {
                keyframeStart.set(anim.keyframes.get(i).position);
                keyframeEnd.set(anim.keyframes.get(i + 1).position);
                if (parent != null) {
                    keyframeStart.mul(parent.transform.worldTransform);
                    keyframeEnd.mul(parent.transform.worldTransform);
                }
                debugDrawer.drawLine(keyframeStart, keyframeEnd, tempVec3);
            }
            debugDrawer.end();
        }
    }

    @Override
    public void dispose() {
        disposed = true;
        Gdx.input.setInputProcessor(null);
        if (threeDManager != null) {
            threeDManager.dispose();
        }
        if (gizmo != null) {
            gizmo.dispose();
        }
        if (gizmoBatch != null) {
            gizmoBatch.dispose();
        }
        if (debugBatch != null) debugBatch.dispose();
        if (keyframeProxyModel != null) keyframeProxyModel.dispose();
        if (audioProxyModel != null) audioProxyModel.dispose();
    }

    public SceneManager getSceneManager() {
        return sceneManager;
    }

    public Gizmo getGizmo() {
        return gizmo;
    }
}
