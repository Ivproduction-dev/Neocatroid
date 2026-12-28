package org.catrobat.catroid.raptor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.physics.bullet.dynamics.btRigidBody;

public class TransformComponent implements Component {
    public Vector3 position = new Vector3();
    public Quaternion rotation = new Quaternion();
    public Vector3 scale = new Vector3(1, 1, 1);

    public transient final Matrix4 worldTransform = new Matrix4();
    private transient final Vector3 lastPosition = new Vector3();
    private transient final Quaternion lastRotation = new Quaternion();
    private transient final Vector3 lastScale = new Vector3();
    private transient TransformComponent lastParent;
    private transient long parentRevision;
    private transient long revision;
    transient boolean pendingApply;
    transient btRigidBody sleepingBody;

    public TransformComponent() {}

    boolean localChanged() {
        return revision == 0 || !lastPosition.equals(position) || !lastRotation.equals(rotation)
                || !lastScale.equals(scale);
    }

    void updateWorld(TransformComponent parent) {
        long parentVersion = parent == null ? 0 : parent.revision;
        if (lastParent == parent && parentRevision == parentVersion && !localChanged()) return;
        lastParent = parent;
        parentRevision = parentVersion;
        lastPosition.set(position);
        lastRotation.set(rotation);
        lastScale.set(scale);
        worldTransform.set(lastPosition, lastRotation, lastScale);
        if (parent != null) worldTransform.mulLeft(parent.worldTransform);
        revision++;
        pendingApply = true;
    }

    public Matrix4 toMatrix() {
        return new Matrix4().set(position, rotation, scale);
    }
}
