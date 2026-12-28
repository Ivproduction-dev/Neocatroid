package org.catrobat.catroid.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.input.GestureDetector.GestureListener;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;

public class EditorCameraController implements GestureListener {

    public Camera camera;
    public boolean enabled = true;
    public boolean isPcMode = false;

    public float rotateSpeed = 0.2f;

    public float baseMoveSpeed = 5f;
    public float maxMoveSpeed = 100f;
    public float acceleration = 30f;
    private float currentMoveSpeed = baseMoveSpeed;
    private boolean buttonAccelerating;

    private final Vector3 buttonVelocity = new Vector3();
    private final Vector3 velocity = new Vector3();
    private final Vector3 tmp = new Vector3();
    private final Vector3 tmp2 = new Vector3();

    public EditorCameraController(Camera camera) {
        this.camera = camera;
    }

    public void resetMotion() {
        buttonVelocity.setZero();
        velocity.setZero();
        buttonAccelerating = false;
        enabled = true;
        currentMoveSpeed = baseMoveSpeed;
        camera.update();
    }

    public void onCameraMove(float x, float y, float z) {
        buttonVelocity.add(x, y, z);
    }

    public void onCameraAccelerate(boolean accelerate) {
        buttonAccelerating = accelerate;
    }

    public void update(float delta) {
        if (!enabled) return;

        velocity.set(buttonVelocity);
        if (isPcMode) {
            handlePcInputs();
        }

        if (buttonAccelerating || (isPcMode && (Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT)))) {
            currentMoveSpeed = Math.min(currentMoveSpeed + acceleration * delta, maxMoveSpeed);
        } else {
            currentMoveSpeed = Math.max(currentMoveSpeed - acceleration * delta * 2, baseMoveSpeed);
        }

        if (velocity.isZero()) {
            camera.update();
            return;
        }

        float finalSpeed = currentMoveSpeed * delta;

        if (velocity.z != 0) {
            tmp.set(camera.direction).nor().scl(finalSpeed * velocity.z);
            camera.position.add(tmp);
        }
        if (velocity.x != 0) {
            tmp.set(camera.direction).crs(camera.up).nor().scl(finalSpeed * velocity.x);
            camera.position.add(tmp);
        }
        if (velocity.y != 0) {
            tmp.set(camera.up).nor().scl(finalSpeed * velocity.y);
            camera.position.add(tmp);
        }
        camera.update();
    }

    private void handlePcInputs() {
        if (Gdx.input.isKeyPressed(Input.Keys.W)) velocity.z++;
        if (Gdx.input.isKeyPressed(Input.Keys.S)) velocity.z--;
        if (Gdx.input.isKeyPressed(Input.Keys.A)) velocity.x--;
        if (Gdx.input.isKeyPressed(Input.Keys.D)) velocity.x++;
        if (Gdx.input.isKeyPressed(Input.Keys.E)) velocity.y++;
        if (Gdx.input.isKeyPressed(Input.Keys.Q)) velocity.y--;

        if (Gdx.input.isButtonPressed(Input.Buttons.RIGHT) || Gdx.input.isButtonPressed(Input.Buttons.LEFT)) {

            float deltaX = -Gdx.input.getDeltaX() * rotateSpeed;
            float deltaY = -Gdx.input.getDeltaY() * rotateSpeed;

            if (deltaX != 0) {
                camera.rotate(Vector3.Y, deltaX);
            }
            if (deltaY != 0) {
                tmp.set(camera.direction).crs(camera.up).nor();
                camera.rotate(tmp, deltaY);
            }
        }
    }

    @Override
    public boolean pan(float x, float y, float deltaX, float deltaY) {
        if (!enabled) return false;

        if (isPcMode) return false;

        camera.rotate(Vector3.Y, -deltaX * rotateSpeed);

        tmp.set(camera.direction).nor();
        float dirDotUp = tmp.dot(Vector3.Y);
        float pitchAngle = (float) Math.toDegrees(Math.acos(Math.max(-1f, Math.min(1f, dirDotUp))));
        boolean verticalAllowed = (pitchAngle > 1f || deltaY > 0) && (pitchAngle < 179f || deltaY < 0);

        if (deltaY != 0 && verticalAllowed) {
            tmp2.set(camera.direction).crs(camera.up).nor();
            camera.rotate(tmp2, -deltaY * rotateSpeed);
        }
        camera.update();
        return true;
    }

    @Override
    public boolean zoom(float initialDistance, float distance) {
        if (!enabled || isPcMode || initialDistance <= 0f || distance <= 0f) return false;
        float previous = lastPinchDistance > 0f ? lastPinchDistance : initialDistance;
        lastPinchDistance = distance;
        float distanceToOrigin = Math.max(0.5f, camera.position.len());
        float step = distanceToOrigin * (1f - previous / distance);
        camera.position.mulAdd(camera.direction, Math.max(-5000f, step));
        camera.update();
        return true;
    }

    private float lastPinchDistance;

    @Override
    public boolean touchDown(float x, float y, int pointer, int button) {
        return enabled;
    }

    @Override public boolean panStop(float x, float y, int pointer, int button) { return false; }
    @Override public boolean pinch(Vector2 p1, Vector2 p2, Vector2 p3, Vector2 p4) { return false; }
    @Override public void pinchStop() { lastPinchDistance = 0f; }
    @Override public boolean longPress(float x, float y) { return false; }
    @Override public boolean fling(float vX, float vY, int b) { return false; }
    @Override public boolean tap(float x, float y, int count, int button) { return false; }
}
