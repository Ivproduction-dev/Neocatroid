package org.catrobat.catroid.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.VertexAttributes.Usage;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder;
import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Plane;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import org.catrobat.catroid.raptor.ColliderShapeData;
import org.catrobat.catroid.raptor.GameObject;
import org.catrobat.catroid.raptor.KeyframeData;
import org.catrobat.catroid.raptor.PhysicsComponent;
import org.catrobat.catroid.raptor.SceneManager;

public class Gizmo {

    private enum Axis { NONE, X, Y, Z }

    private final SceneManager sceneManager;
    private final Camera camera;
    private final EditorActivity activity;

    private ModelInstance gizmoTranslateX, gizmoTranslateY, gizmoTranslateZ;
    private ModelInstance gizmoRotateX, gizmoRotateY, gizmoRotateZ;
    private ModelInstance gizmoScaleBoxX, gizmoScaleBoxY, gizmoScaleBoxZ;
    private ModelInstance gizmoScaleLineX, gizmoScaleLineY, gizmoScaleLineZ;
    private final java.util.List<Model> ownedModels = new java.util.ArrayList<>();
    private final BoundingBox boxX = new BoundingBox(), boxY = new BoundingBox(), boxZ = new BoundingBox();

    private EditorTool currentTool = EditorTool.TRANSLATE;
    private Axis selectedAxis = Axis.NONE;


    private GameObject selectedObject = null;
    private ColliderShapeData selectedCollider = null;
    private KeyframeData selectedKeyframe = null;

    private final Vector3 intersectionPoint = new Vector3();
    private final Plane dragPlane = new Plane();
    private final Vector3 dragStartPoint = new Vector3();
    private final Vector3 initialTouchPoint = new Vector3();
    private final Vector3 dragCurrentPoint = new Vector3();

    private final Vector3 dragStartPos = new Vector3();
    private final Quaternion dragStartRot = new Quaternion();
    private final Vector3 dragStartScale = new Vector3();
    private boolean isTransforming = false;
    private boolean dragApplied = false;

    private final Quaternion tmpParentRot = new Quaternion();
    private final Quaternion tmpDelta = new Quaternion();
    private final Vector3 gizmoPosition = new Vector3();
    private final Vector3 dragVector = new Vector3();
    private final Vector3 axisVector = new Vector3();
    private final Vector3 worldTranslation = new Vector3();
    private final Vector3 scaleVector = new Vector3();
    private final Vector3 newScale = new Vector3();
    private final Vector3 currentVector = new Vector3();
    private final Vector3 startVector = new Vector3();
    private final Vector3 projectedStart = new Vector3();
    private final Vector3 projectedCurrent = new Vector3();
    private final Vector3 planeNormal = new Vector3();
    private final Vector3 crossVector = new Vector3();
    private final Matrix4 inverseTransform = new Matrix4();
    private final Quaternion axisRotation = new Quaternion();


    public Gizmo(EditorActivity activity, SceneManager sceneManager, Camera camera) {
        this.activity = activity;
        this.sceneManager = sceneManager;
        this.camera = camera;
        createModels();
    }

    private void createModels() {
        ModelBuilder modelBuilder = new ModelBuilder();
        long usage = Usage.Position | Usage.Normal;

        Model arrowXModel = modelBuilder.createArrow(0, 0, 0, 1, 0, 0, 0.25f, 0.1f, 10, GL20.GL_TRIANGLES, new Material(ColorAttribute.createDiffuse(Color.RED)), usage);
        Model arrowYModel = modelBuilder.createArrow(0, 0, 0, 0, 1, 0, 0.25f, 0.1f, 10, GL20.GL_TRIANGLES, new Material(ColorAttribute.createDiffuse(Color.GREEN)), usage);
        Model arrowZModel = modelBuilder.createArrow(0, 0, 0, 0, 0, 1, 0.25f, 0.1f, 10, GL20.GL_TRIANGLES, new Material(ColorAttribute.createDiffuse(Color.BLUE)), usage);
        ownedModels.add(arrowXModel); ownedModels.add(arrowYModel); ownedModels.add(arrowZModel);
        gizmoTranslateX = new ModelInstance(arrowXModel);
        gizmoTranslateY = new ModelInstance(arrowYModel);
        gizmoTranslateZ = new ModelInstance(arrowZModel);

        Model ringXModel = modelBuilder.createCylinder(2, 0.04f, 2, 32, new Material(ColorAttribute.createDiffuse(Color.RED)), usage);
        gizmoRotateX = new ModelInstance(ringXModel);

        Model ringYModel = modelBuilder.createCylinder(2, 0.04f, 2, 32, new Material(ColorAttribute.createDiffuse(Color.GREEN)), usage);
        gizmoRotateY = new ModelInstance(ringYModel);

        Model ringZModel = modelBuilder.createCylinder(2, 0.04f, 2, 32, new Material(ColorAttribute.createDiffuse(Color.BLUE)), usage);
        ownedModels.add(ringXModel); ownedModels.add(ringYModel); ownedModels.add(ringZModel);
        gizmoRotateZ = new ModelInstance(ringZModel);

        Model cubeModel = modelBuilder.createBox(0.2f, 0.2f, 0.2f, new Material(), usage);
        ownedModels.add(cubeModel);
        gizmoScaleBoxX = new ModelInstance(cubeModel);
        gizmoScaleBoxX.materials.get(0).set(ColorAttribute.createDiffuse(Color.RED));
        gizmoScaleBoxY = new ModelInstance(cubeModel);
        gizmoScaleBoxY.materials.get(0).set(ColorAttribute.createDiffuse(Color.GREEN));
        gizmoScaleBoxZ = new ModelInstance(cubeModel);
        gizmoScaleBoxZ.materials.get(0).set(ColorAttribute.createDiffuse(Color.BLUE));

        Model stickModel = modelBuilder.createCylinder(0.05f, 1f, 0.05f, 8, new Material(ColorAttribute.createDiffuse(Color.WHITE)), usage);
        ownedModels.add(stickModel);
        gizmoScaleLineX = new ModelInstance(stickModel);
        gizmoScaleLineX.materials.get(0).set(ColorAttribute.createDiffuse(Color.RED));
        gizmoScaleLineY = new ModelInstance(stickModel);
        gizmoScaleLineY.materials.get(0).set(ColorAttribute.createDiffuse(Color.GREEN));
        gizmoScaleLineZ = new ModelInstance(stickModel);
        gizmoScaleLineZ.materials.get(0).set(ColorAttribute.createDiffuse(Color.BLUE));
    }


    public void setSelectedObject(GameObject go) {
        this.selectedObject = go;
        this.selectedCollider = null;
        this.selectedKeyframe = null;
    }

    public void dispose() {
        if (ownedModels != null) {
            for (Model model : ownedModels) {
                if (model != null) {
                    model.dispose();
                }
            }
            ownedModels.clear();
        }
        gizmoTranslateX = null; gizmoTranslateY = null; gizmoTranslateZ = null;
        gizmoRotateX = null; gizmoRotateY = null; gizmoRotateZ = null;
        gizmoScaleBoxX = null; gizmoScaleBoxY = null; gizmoScaleBoxZ = null;
        gizmoScaleLineX = null; gizmoScaleLineY = null; gizmoScaleLineZ = null;
    }

    public void setSelected(GameObject go, ColliderShapeData collider) {
        this.selectedObject = go;
        this.selectedCollider = collider;
        this.selectedKeyframe = null;
    }

    public void setSelectedKeyframe(GameObject owner, KeyframeData frame) {
        this.selectedObject = owner;
        this.selectedCollider = null;
        this.selectedKeyframe = frame;
    }

    public KeyframeData getSelectedKeyframe() {
        return selectedKeyframe;
    }

    public void setCurrentTool(EditorTool tool) {
        if (selectedAxis != Axis.NONE) tintAxis(selectedAxis, axisColor(selectedAxis));
        selectedAxis = Axis.NONE;
        this.currentTool = tool;
    }

    public boolean isDragging() {
        return selectedAxis != Axis.NONE;
    }



    private Vector3 getGizmoPosition() {
        if (selectedKeyframe != null) {
            GameObject parent = sceneManager.findGameObject(selectedObject.parentId);
            gizmoPosition.set(selectedKeyframe.position);
            if (parent != null) gizmoPosition.mul(parent.transform.worldTransform);
            return gizmoPosition;
        }
        if (selectedObject == null) {
            return Vector3.Zero;
        }

        selectedObject.transform.worldTransform.getTranslation(gizmoPosition);

        if (selectedCollider != null) {
            gizmoPosition.set(selectedCollider.centerOffset).mul(selectedObject.transform.worldTransform);
        }

        return gizmoPosition;
    }

    public void render(ModelBatch batch) {
        if (selectedObject == null || currentTool == EditorTool.HAND) return;

        Vector3 pos = getGizmoPosition();
        Gdx.gl.glClear(GL20.GL_DEPTH_BUFFER_BIT);
        batch.begin(camera);
        float distance = camera.position.dst(pos);
        float scale = distance * 0.15f;

        switch (currentTool) {
            case TRANSLATE:
                renderAxis(batch, gizmoTranslateX, pos, scale);
                renderAxis(batch, gizmoTranslateY, pos, scale);
                renderAxis(batch, gizmoTranslateZ, pos, scale);
                break;
            case ROTATE:
                float ringScale = scale * 0.6f;
                gizmoRotateX.transform.setToTranslation(pos).scl(ringScale).rotate(Vector3.Z, 90);
                gizmoRotateY.transform.setToTranslation(pos).scl(ringScale);
                gizmoRotateZ.transform.setToTranslation(pos).scl(ringScale).rotate(Vector3.X, 90);
                batch.render(gizmoRotateX);
                batch.render(gizmoRotateY);
                batch.render(gizmoRotateZ);
                break;
            case SCALE:
                gizmoScaleLineX.transform.setToTranslation(pos).scl(scale).rotate(Vector3.Z, -90).translate(0, 0.5f, 0);
                gizmoScaleLineY.transform.setToTranslation(pos).scl(scale).translate(0, 0.5f, 0);
                gizmoScaleLineZ.transform.setToTranslation(pos).scl(scale).rotate(Vector3.X, 90).translate(0, 0.5f, 0);
                batch.render(gizmoScaleLineX);
                batch.render(gizmoScaleLineY);
                batch.render(gizmoScaleLineZ);
                gizmoScaleBoxX.transform.setToTranslation(pos).translate(scale, 0, 0).scl(scale);
                gizmoScaleBoxY.transform.setToTranslation(pos).translate(0, scale, 0).scl(scale);
                gizmoScaleBoxZ.transform.setToTranslation(pos).translate(0, 0, scale).scl(scale);
                batch.render(gizmoScaleBoxX);
                batch.render(gizmoScaleBoxY);
                batch.render(gizmoScaleBoxZ);
                break;
        }
        batch.end();
    }

    private void renderAxis(ModelBatch batch, ModelInstance instance, Vector3 position, float scale) {
        instance.transform.setToTranslation(position).scl(scale);
        batch.render(instance);
    }

    private boolean toLocalDelta(GameObject parent, Vector3 delta) {
        if (parent == null) return true;
        Matrix4 world = parent.transform.worldTransform;
        if (Math.abs(world.det()) < 0.000001f) return false;
        delta.rot(inverseTransform.set(world).inv());
        return true;
    }

    private static float snap(float value, float step) {
        return Math.round(value / step) * step;
    }

    public void touchDragged(Ray pickRay) {
        if (selectedAxis == Axis.NONE || selectedObject == null) return;
        if (sceneManager.findGameObject(selectedObject.id) != selectedObject) {
            selectedAxis = Axis.NONE;
            isTransforming = false;
            return;
        }
        if (!Intersector.intersectRayPlane(pickRay, dragPlane, dragCurrentPoint)) return;

        dragVector.set(dragCurrentPoint).sub(dragStartPoint);
        axisVector.set(0, 0, 0);
        if (selectedAxis == Axis.X) axisVector.x = 1f;
        if (selectedAxis == Axis.Y) axisVector.y = 1f;
        if (selectedAxis == Axis.Z) axisVector.z = 1f;

        if (selectedCollider != null) {
            PhysicsComponent physics = selectedObject.getComponent(PhysicsComponent.class);
            if (physics == null) return;

            switch (currentTool) {
                case TRANSLATE: {
                    float projection = dragVector.dot(axisVector);
                    worldTranslation.set(axisVector).scl(projection);

                    if (!toLocalDelta(selectedObject, worldTranslation)) return;
                    selectedCollider.centerOffset.add(worldTranslation);
                    break;
                }
                case SCALE: {
                    float projection = dragVector.dot(axisVector);
                    scaleVector.set(axisVector).scl(projection * 0.5f);

                    if (selectedCollider.type == ColliderShapeData.ShapeType.SPHERE || selectedCollider.type == ColliderShapeData.ShapeType.CAPSULE) {
                        float amount = scaleVector.len() * Math.signum(scaleVector.dot(axisVector));
                        selectedCollider.radius = Math.max(0.01f, selectedCollider.radius + amount);
                        if (selectedCollider.type == ColliderShapeData.ShapeType.CAPSULE) {
                            selectedCollider.size.y = Math.max(0.01f, selectedCollider.size.y + amount * 2);
                        }
                    } else {
                        selectedCollider.size.add(scaleVector);
                        selectedCollider.size.x = Math.max(0.01f, selectedCollider.size.x);
                        selectedCollider.size.y = Math.max(0.01f, selectedCollider.size.y);
                        selectedCollider.size.z = Math.max(0.01f, selectedCollider.size.z);
                    }
                    break;
                }
                case ROTATE:
                    break;
            }

        } else if (selectedKeyframe != null) {
            switch (currentTool) {
                case TRANSLATE: {
                    float projection = dragVector.dot(axisVector);
                    worldTranslation.set(axisVector).scl(projection);
                    if (!toLocalDelta(sceneManager.findGameObject(selectedObject.parentId), worldTranslation)) return;
                    selectedKeyframe.position.add(worldTranslation);
                    break;
                }
                case SCALE: {
                    float projection = dragVector.dot(axisVector);
                    float scaleAmount = projection * 0.1f;
                    selectedKeyframe.scale.mulAdd(axisVector, scaleAmount);
                    if (selectedKeyframe.scale.x < 0.01f) selectedKeyframe.scale.x = 0.01f;
                    if (selectedKeyframe.scale.y < 0.01f) selectedKeyframe.scale.y = 0.01f;
                    if (selectedKeyframe.scale.z < 0.01f) selectedKeyframe.scale.z = 0.01f;
                    break;
                }
                case ROTATE: {
                    currentVector.set(dragCurrentPoint).sub(getGizmoPosition());
                    startVector.set(dragStartPoint).sub(getGizmoPosition());
                    projectedStart.set(startVector).mulAdd(axisVector,
                            -startVector.dot(axisVector)).nor();
                    projectedCurrent.set(currentVector).mulAdd(axisVector,
                            -currentVector.dot(axisVector)).nor();

                    float angle = (float) Math.toDegrees(Math.acos(clamp(
                            projectedStart.dot(projectedCurrent), -1f, 1f)));

                    if (Float.isNaN(angle) || angle < 0.01f) break;

                    float sign = Math.signum(crossVector.set(projectedStart).crs(projectedCurrent).dot(axisVector));

                    axisRotation.set(axisVector, angle * sign);
                    selectedKeyframe.rotation.mulLeft(axisRotation);
                    break;
                }
            }
        } else {
            boolean snapEnabled = Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                    || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT);
            dragVector.set(dragCurrentPoint).sub(initialTouchPoint);
            switch (currentTool) {
                case TRANSLATE: {
                    float projection = dragVector.dot(axisVector);
                    GameObject parent = sceneManager.findGameObject(selectedObject.parentId);
                    if (snapEnabled) {
                        startVector.set(dragStartPos);
                        if (parent != null) startVector.mul(parent.transform.worldTransform);
                        float start = startVector.dot(axisVector);
                        projection = snap(start + projection, 1f) - start;
                    }
                    worldTranslation.set(axisVector).scl(projection);
                    if (!toLocalDelta(parent, worldTranslation)) return;
                    sceneManager.setPosition(selectedObject, worldTranslation.add(dragStartPos));
                    break;
                }
                case SCALE: {
                    float projection = dragVector.dot(axisVector);
                    float scaleAmount = projection * 0.1f;
                    if (snapEnabled) {
                        float start = dragStartScale.dot(axisVector);
                        scaleAmount = snap(start + scaleAmount, 1f) - start;
                    }
                    newScale.set(dragStartScale).mulAdd(axisVector, scaleAmount);

                    if (newScale.x < 0.01f) newScale.x = 0.01f;
                    if (newScale.y < 0.01f) newScale.y = 0.01f;
                    if (newScale.z < 0.01f) newScale.z = 0.01f;
                    sceneManager.setScale(selectedObject, newScale);
                    break;
                }
                case ROTATE: {
                    currentVector.set(dragCurrentPoint).sub(getGizmoPosition());
                    startVector.set(initialTouchPoint).sub(getGizmoPosition());
                    projectedStart.set(startVector).mulAdd(axisVector,
                            -startVector.dot(axisVector)).nor();
                    projectedCurrent.set(currentVector).mulAdd(axisVector,
                            -currentVector.dot(axisVector)).nor();

                    float angle = (float) Math.toDegrees(Math.atan2(
                            crossVector.set(projectedStart).crs(projectedCurrent).dot(axisVector),
                            projectedStart.dot(projectedCurrent)));
                    if (!Float.isFinite(angle)) break;
                    axisRotation.set(axisVector, snapEnabled ? snap(angle, 15f) : angle);

                    GameObject parent = selectedObject.parentId == null ? null
                            : sceneManager.findGameObject(selectedObject.parentId);
                    if (parent != null) {
                        parent.transform.worldTransform.getRotation(tmpParentRot, true);
                        tmpDelta.set(tmpParentRot).conjugate();
                        tmpDelta.mul(axisRotation);
                        tmpDelta.mul(tmpParentRot);
                        axisRotation.set(tmpDelta);
                    }

                    sceneManager.setRotation(selectedObject, axisRotation.mul(dragStartRot).nor());
                    break;
                }
            }
        }
        dragApplied = true;
        dragStartPoint.set(dragCurrentPoint);
    }

    public boolean touchDown(Ray pickRay) {
        if (selectedObject == null || currentTool == EditorTool.HAND) return false;

        if (selectedAxis != Axis.NONE) tintAxis(selectedAxis, axisColor(selectedAxis));
        selectedAxis = Axis.NONE;
        float closestDist = Float.MAX_VALUE;

        ModelInstance handleX, handleY, handleZ;
        switch (currentTool) {
            case TRANSLATE: handleX = gizmoTranslateX; handleY = gizmoTranslateY; handleZ = gizmoTranslateZ; break;
            case ROTATE:    handleX = gizmoRotateX;    handleY = gizmoRotateY;    handleZ = gizmoRotateZ;    break;
            case SCALE:
                handleX = gizmoScaleBoxX;     handleY = gizmoScaleBoxY;     handleZ = gizmoScaleBoxZ;
                break;
            default: return false;
        }

        dragStartPos.set(selectedObject.transform.position);
        dragStartRot.set(selectedObject.transform.rotation);
        dragStartScale.set(selectedObject.transform.scale);

        handleX.calculateBoundingBox(boxX).mul(handleX.transform);
        handleY.calculateBoundingBox(boxY).mul(handleY.transform);
        handleZ.calculateBoundingBox(boxZ).mul(handleZ.transform);

        float dist;
        if ((dist = intersect(pickRay, boxX)) < closestDist) { closestDist = dist; selectedAxis = Axis.X; }
        if ((dist = intersect(pickRay, boxY)) < closestDist) { closestDist = dist; selectedAxis = Axis.Y; }
        if ((dist = intersect(pickRay, boxZ)) < closestDist) { closestDist = dist; selectedAxis = Axis.Z; }

        if (selectedAxis != Axis.NONE) {
            setupDragPlane(getGizmoPosition());
            if (!Intersector.intersectRayPlane(pickRay, dragPlane, dragStartPoint)) {
                selectedAxis = Axis.NONE;
                return false;
            }
            initialTouchPoint.set(dragStartPoint);
            tintAxis(selectedAxis, Color.YELLOW);
            isTransforming = true;
            dragApplied = false;
            return true;
        }
        return false;
    }

    private float intersect(Ray ray, BoundingBox box) {
        if (Intersector.intersectRayBounds(ray, box, intersectionPoint)) {
            return ray.origin.dst2(intersectionPoint);
        }
        return Float.MAX_VALUE;
    }

    private ModelInstance axisHandle(Axis axis) {
        switch (currentTool) {
            case TRANSLATE:
                return axis == Axis.X ? gizmoTranslateX
                        : axis == Axis.Y ? gizmoTranslateY : gizmoTranslateZ;
            case ROTATE:
                return axis == Axis.X ? gizmoRotateX
                        : axis == Axis.Y ? gizmoRotateY : gizmoRotateZ;
            case SCALE:
                return axis == Axis.X ? gizmoScaleBoxX
                        : axis == Axis.Y ? gizmoScaleBoxY : gizmoScaleBoxZ;
            default:
                return null;
        }
    }

    private Color axisColor(Axis axis) {
        return axis == Axis.X ? Color.RED : axis == Axis.Y ? Color.GREEN : Color.BLUE;
    }

    private void tintAxis(Axis axis, Color color) {
        if (currentTool == EditorTool.SCALE) {
            if (axis == Axis.X) {
                tintHandle(gizmoScaleBoxX, color);
                tintHandle(gizmoScaleLineX, color);
            } else if (axis == Axis.Y) {
                tintHandle(gizmoScaleBoxY, color);
                tintHandle(gizmoScaleLineY, color);
            } else if (axis == Axis.Z) {
                tintHandle(gizmoScaleBoxZ, color);
                tintHandle(gizmoScaleLineZ, color);
            }
            return;
        }
        tintHandle(axisHandle(axis), color);
    }

    private void tintHandle(ModelInstance handle, Color color) {
        if (handle != null && !handle.materials.isEmpty()) {
            handle.materials.get(0).set(ColorAttribute.createDiffuse(color));
        }
    }

    private float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private void setupDragPlane(Vector3 origin) {
        planeNormal.set(camera.direction).scl(-1f);
        dragPlane.set(origin, planeNormal);
    }

    public void touchUp() {
        if (isTransforming && selectedObject != null) {
            isTransforming = false;
            if (!dragStartPos.epsilonEquals(selectedObject.transform.position, 0.001f) ||
                    !dragStartRot.equals(selectedObject.transform.rotation) ||
                    !dragStartScale.epsilonEquals(selectedObject.transform.scale, 0.001f)) {
                UndoManager undoManager = activity.getUndoManager();
                if (undoManager != null) {
                    undoManager.pushCommand(
                            new Commands.TransformCommand(sceneManager, selectedObject, dragStartPos, dragStartRot, dragStartScale)
                    );
                }
            }
        }

        if (selectedObject != null && selectedAxis != Axis.NONE && dragApplied) {
            if (selectedCollider != null) {
                PhysicsComponent physics = selectedObject.getComponent(PhysicsComponent.class);
                if (physics != null) {
                    sceneManager.setPhysicsComponent(selectedObject, physics);
                }
            }
            GameObject target = selectedObject;
            activity.runOnUiThread(() -> {
                if (activity.getInspectorManager() != null && activity.getInspectorManager().getSelectedObject() == target) {
                    activity.getInspectorManager().populateInspector(target);
                }
            });
        }
        if (selectedAxis != Axis.NONE) tintAxis(selectedAxis, axisColor(selectedAxis));
        selectedAxis = Axis.NONE;
        dragApplied = false;
    }

    public GameObject getSelectedObject() {
        return selectedObject;
    }
}
