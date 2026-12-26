package org.catrobat.catroid.physics.v2;

import android.util.Log;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector2;

import org.catrobat.catroid.content.Look;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.physics.IPhysicsObject;
import org.catrobat.catroid.physics.IPhysicsWorld;
import org.catrobat.catroid.physics.PhysicalCollision;
import org.catrobat.catroid.physics.PhysicsBoundaryBox;
import org.catrobat.catroid.physics.PhysicsCollisionListener;
import org.catrobat.catroid.physics.PhysicsWorld;
import org.catrobat.catroid.physics.PhysicsWorldConverter;
import org.catrobat.catroid.physics.shapebuilder.PhysicsShapeBuilder;
import org.catrobat.catroid.sensing.CollisionGrid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class V2PhysicsWorld implements IPhysicsWorld {

    private static final String TAG = V2PhysicsWorld.class.getSimpleName();
    private static final float FIXED_TIMESTEP = 1.0f / 60.0f;
    private static final float MAX_FRAME_TIME = 1.0f / 30.0f;
    private static final int SUB_STEPS = 4;
    private static final float FRAME_SIZE = 200.0f;

    private static boolean nativeLoaded;

    static {
        try {
            System.loadLibrary("neo2d_box2d");
            nativeLoaded = true;
        } catch (Throwable t) {
            Log.e(TAG, "neo2d_box2d load failed", t);
            nativeLoaded = false;
        }
    }

    static boolean isNativeLoaded() {
        return nativeLoaded;
    }

    private boolean disposed;
    private long worldHandle;
    private final ConcurrentHashMap<Sprite, V2PhysicsObject> physicsObjects =
            new ConcurrentHashMap<>();
    private final List<Sprite> activeVerticalBounces =
            Collections.synchronizedList(new ArrayList<>());
    private final List<Sprite> activeHorizontalBounces =
            Collections.synchronizedList(new ArrayList<>());
    private static final class Joint {
        final long handle;
        final long bodyA;
        final long bodyB;

        Joint(long handle, long bodyA, long bodyB) {
            this.handle = handle;
            this.bodyA = bodyA;
            this.bodyB = bodyB;
        }
    }

    private final ConcurrentHashMap<String, Joint> joints = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Object> bodyUserData = new ConcurrentHashMap<>();
    private final Set<Long> sensorBodies =
            Collections.newSetFromMap(new ConcurrentHashMap<Long, Boolean>());
    private final List<Long> boundaryBodies = Collections.synchronizedList(new ArrayList<>());

    private final PhysicsCollisionListener collisionListener = new PhysicsCollisionListener(this);
    private final long[] contactPairs = new long[2 + 2 * Box2D31Bridge.MAX_CONTACT_PAIRS];
    private final long[] rayHits = new long[Box2D31Bridge.MAX_RAY_HITS * Box2D31Bridge.RAY_HIT_STRIDE];
    private long stepVersion;

    private final float activeAreaWidthFactor;
    private final float activeAreaHeightFactor;
    private final Vector2 activeArea;
    private final Vector2 activeAreaCenter = new Vector2(0.0f, 0.0f);
    private final Vector2 gravity = new Vector2(PhysicsWorld.DEFAULT_GRAVITY);
    private float accumulator;

    private final Map<String, PhysicsWorld.RayCastResult> rayCastResults =
            new ConcurrentHashMap<>();

    public V2PhysicsWorld(float gravityX, float gravityY) {
        this(gravityX, gravityY, PhysicsWorld.DEFAULT_ACTIVE_AREA_WIDTH_FACTOR,
                PhysicsWorld.DEFAULT_ACTIVE_AREA_HEIGHT_FACTOR, 1920, 1080);
    }

    public V2PhysicsWorld(float gravityX, float gravityY, float areaWidthFactor,
            float areaHeightFactor, int width, int height) {
        activeAreaWidthFactor = areaWidthFactor;
        activeAreaHeightFactor = areaHeightFactor;
        activeArea = new Vector2(width * activeAreaWidthFactor, height * activeAreaHeightFactor);
        gravity.set(gravityX, gravityY);
        if (nativeLoaded) {
            worldHandle = Box2D31Bridge.nCreateWorld(gravityX, gravityY);
        }
        createBoundaryBox(width, height);
    }

    long getWorldHandle() {
        return worldHandle;
    }

    long stepVersion() {
        return stepVersion;
    }

    boolean isDisposed() {
        return disposed;
    }

    private boolean alive() {
        return nativeLoaded && !disposed && worldHandle != 0;
    }

    private void createBoundaryBox(int width, int height) {
        if (!alive()) {
            return;
        }
        float boxWidth = PhysicsWorldConverter.convertNormalToBox2dCoordinate(width);
        float boxHeight = PhysicsWorldConverter.convertNormalToBox2dCoordinate(height);
        float element = PhysicsWorldConverter.convertNormalToBox2dCoordinate(FRAME_SIZE);
        float half = element / 2.0f;
        addBoundarySide(0f, boxHeight / 2f + half, boxWidth, element,
                PhysicsBoundaryBox.BoundaryBoxIdentifier.BBI_HORIZONTAL);
        addBoundarySide(0f, -boxHeight / 2f - half, boxWidth, element,
                PhysicsBoundaryBox.BoundaryBoxIdentifier.BBI_HORIZONTAL);
        addBoundarySide(-boxWidth / 2f - half, 0f, element, boxHeight,
                PhysicsBoundaryBox.BoundaryBoxIdentifier.BBI_VERTICAL);
        addBoundarySide(boxWidth / 2f + half, 0f, element, boxHeight,
                PhysicsBoundaryBox.BoundaryBoxIdentifier.BBI_VERTICAL);
    }

    private void addBoundarySide(float cx, float cy, float w, float h,
            PhysicsBoundaryBox.BoundaryBoxIdentifier identifier) {
        long body = Box2D31Bridge.nCreateBody(worldHandle, 0, 0f, 0f, 0f,
                false, false, 0f, 0f, 0f);
        if (body == 0) {
            return;
        }
        float hx = w / 2f;
        float hy = h / 2f;
        Box2D31Bridge.nAddPolygon(body, 0f, 0f, 0f, PhysicsWorld.CATEGORY_BOUNDARYBOX,
                PhysicsWorld.MASK_BOUNDARYBOX, false,
                new float[]{cx - hx, cy - hy, cx + hx, cy - hy, cx + hx, cy + hy,
                        cx - hx, cy + hy});
        bodyUserData.put(body, identifier);
        boundaryBodies.add(body);
    }

    void setBodyUserData(long bodyHandle, Object data) {
        if (data == null) {
            bodyUserData.remove(bodyHandle);
        } else {
            bodyUserData.put(bodyHandle, data);
        }
    }

    void noteSensorBody(long bodyHandle, boolean sensor) {
        if (sensor) {
            sensorBodies.add(bodyHandle);
        } else {
            sensorBodies.remove(bodyHandle);
        }
    }

    void setBodyGravityScale(long bodyHandle, float scale) {
        if (alive()) {
            Box2D31Bridge.nSetGravityScale(bodyHandle, scale);
        }
    }

    void setBodyBullet(long bodyHandle, boolean bullet) {
        if (alive()) {
            Box2D31Bridge.nSetBullet(bodyHandle, bullet);
        }
    }

    void setBodyFixedRotation(long bodyHandle, boolean fixed) {
        if (alive()) {
            Box2D31Bridge.nSetFixedRotation(bodyHandle, fixed);
        }
    }

    void setBodyLinearDamping(long bodyHandle, float damping) {
        if (alive()) {
            Box2D31Bridge.nSetLinearDamping(bodyHandle, damping);
        }
    }

    void setBodyAngularDamping(long bodyHandle, float damping) {
        if (alive()) {
            Box2D31Bridge.nSetAngularDamping(bodyHandle, damping);
        }
    }

    void setBodyCollisionBits(long bodyHandle, short categoryBits, short maskBits) {
        if (alive()) {
            Box2D31Bridge.nSetBodyFilter(bodyHandle, categoryBits & 0xFFFFL,
                    maskBits & 0xFFFFL);
        }
    }

    @Override
    public Vector2 getActiveArea() {
        return activeArea;
    }

    @Override
    public void setActiveAreaCenter(float x, float y) {
        activeAreaCenter.set(x, y);
    }

    @Override
    public float getActiveAreaCenterX() {
        return activeAreaCenter.x;
    }

    @Override
    public float getActiveAreaCenterY() {
        return activeAreaCenter.y;
    }

    @Override
    public void setBounceOnce(Sprite sprite,
            PhysicsBoundaryBox.BoundaryBoxIdentifier boundaryBoxIdentifier) {
        IPhysicsObject object = physicsObjects.get(sprite);
        if (object == null) {
            return;
        }
        object.setIfOnEdgeBounce(true, sprite);
        switch (boundaryBoxIdentifier) {
            case BBI_HORIZONTAL:
                activeHorizontalBounces.add(sprite);
                break;
            case BBI_VERTICAL:
                activeVerticalBounces.add(sprite);
                break;
        }
    }

    @Override
    public void step(float deltaTime) {
        if (!alive()) {
            return;
        }
        accumulator += Math.min(deltaTime, MAX_FRAME_TIME);
        if (accumulator > MAX_FRAME_TIME * 5) {
            accumulator = MAX_FRAME_TIME * 5;
        }
        boolean stepped = false;
        while (accumulator >= FIXED_TIMESTEP) {
            stepped = true;
            try {
                Box2D31Bridge.nStep(worldHandle, FIXED_TIMESTEP, SUB_STEPS);
            } catch (Exception exception) {
                Log.e(TAG, "Box2D 3.x step exception: " + Log.getStackTraceString(exception));
            } finally {
                stepVersion++;
                CollisionGrid.physicsStepped();
            }
            accumulator -= FIXED_TIMESTEP;
        }
        if (stepped) {
            pollContactEvents();
        }
        collisionListener.flushDeferredEvents();
    }

    private void pollContactEvents() {
        long[] pairs = contactPairs;
        int length;
        try {
            length = Box2D31Bridge.nPollContactEventsInto(worldHandle, pairs);
        } catch (Exception e) {
            return;
        }
        if (length < 2) {
            return;
        }
        int beginCount = (int) pairs[0];
        int endCount = (int) pairs[1];
        int index = 2;
        for (int i = 0; i < beginCount && index + 1 < length; i++) {
            collisionListener.beginContact(bodyUserData.get(pairs[index]), bodyUserData.get(pairs[index + 1]));
            index += 2;
        }
        for (int i = 0; i < endCount && index + 1 < length; i++) {
            collisionListener.endContact(bodyUserData.get(pairs[index]), bodyUserData.get(pairs[index + 1]));
            index += 2;
        }
    }

    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        joints.clear();
        collisionListener.clear();
        rayCastResults.clear();
        for (V2PhysicsObject object : physicsObjects.values()) {
            object.releaseBody();
        }
        physicsObjects.clear();
        bodyUserData.clear();
        sensorBodies.clear();
        boundaryBodies.clear();
        activeVerticalBounces.clear();
        activeHorizontalBounces.clear();
        if (nativeLoaded && worldHandle != 0) {
            Box2D31Bridge.nDestroyWorld(worldHandle);
            worldHandle = 0;
        }
    }

    @Override
    public void render(Matrix4 perspectiveMatrix) {
    }

    private final Vector2 localA = new Vector2();
    private final Vector2 localB = new Vector2();

    private void toLocal(float[] t, float worldX, float worldY, Vector2 out) {
        float dx = worldX - t[0];
        float dy = worldY - t[1];
        float cos = (float) Math.cos(-t[2]);
        float sin = (float) Math.sin(-t[2]);
        out.set(dx * cos - dy * sin, dx * sin + dy * cos);
    }

    private long createJoint(String jointId, V2PhysicsObject a, V2PhysicsObject b, long jointHandle) {
        if (jointId == null || jointId.isEmpty() || joints.containsKey(jointId)
                || jointHandle == 0) {
            if (jointHandle != 0) {
                Box2D31Bridge.nDestroyJoint(jointHandle);
            }
            return 0;
        }
        joints.put(jointId, new Joint(jointHandle, a.getBodyHandle(), b.getBodyHandle()));
        return jointHandle;
    }

    @Override
    public boolean createPrismaticJoint(String jointId, Sprite spriteA, Sprite spriteB,
            Vector2 worldAnchor, Vector2 worldAxis) {
        V2PhysicsObject objA = (V2PhysicsObject) getPhysicsObject(spriteA);
        V2PhysicsObject objB = (V2PhysicsObject) getPhysicsObject(spriteB);
        if (!alive() || objA == null || objB == null) {
            return false;
        }
        Vector2 anchor = PhysicsWorldConverter.convertCatroidToBox2dVector(worldAnchor);
        float[] transformA = objA.readTransform();
        float axisCos = (float) Math.cos(-transformA[2]);
        float axisSin = (float) Math.sin(-transformA[2]);
        Vector2 axis = new Vector2(worldAxis.x * axisCos - worldAxis.y * axisSin,
                worldAxis.x * axisSin + worldAxis.y * axisCos);
        toLocal(transformA, anchor.x, anchor.y, localA);
        toLocal(objB.readTransform(), anchor.x, anchor.y, localB);
        return createJoint(jointId, objA, objB, Box2D31Bridge.nCreatePrismaticJoint(worldHandle,
                objA.getBodyHandle(), objB.getBodyHandle(),
                localA.x, localA.y, localB.x, localB.y, axis.x, axis.y, false)) != 0;
    }

    @Override
    public boolean createRevoluteJoint(String jointId, Sprite spriteA, Sprite spriteB,
            Vector2 worldAnchorPoint) {
        V2PhysicsObject objA = (V2PhysicsObject) getPhysicsObject(spriteA);
        V2PhysicsObject objB = (V2PhysicsObject) getPhysicsObject(spriteB);
        if (!alive() || objA == null || objB == null) {
            return false;
        }
        Vector2 anchor = PhysicsWorldConverter.convertCatroidToBox2dVector(worldAnchorPoint);
        toLocal(objA.readTransform(), anchor.x, anchor.y, localA);
        toLocal(objB.readTransform(), anchor.x, anchor.y, localB);
        return createJoint(jointId, objA, objB, Box2D31Bridge.nCreateRevoluteJoint(worldHandle,
                objA.getBodyHandle(), objB.getBodyHandle(),
                localA.x, localA.y, localB.x, localB.y, false)) != 0;
    }

    @Override
    public boolean createDistanceJoint(String jointId, Sprite spriteA, Sprite spriteB,
            Float length, Float frequency, Float damping) {
        V2PhysicsObject objA = (V2PhysicsObject) getPhysicsObject(spriteA);
        V2PhysicsObject objB = (V2PhysicsObject) getPhysicsObject(spriteB);
        if (!alive() || objA == null || objB == null) {
            return false;
        }
        float jointLength;
        if (length != null) {
            jointLength = PhysicsWorldConverter.convertNormalToBox2dCoordinate(length);
        } else {
            float[] posA = objA.readTransform();
            float[] posB = objB.readTransform();
            jointLength = Vector2.len(posB[0] - posA[0], posB[1] - posA[1]);
        }
        float hertz = frequency != null ? frequency : 0f;
        float dampingRatio = damping != null ? damping : 0f;
        return createJoint(jointId, objA, objB, Box2D31Bridge.nCreateDistanceJoint(worldHandle,
                objA.getBodyHandle(), objB.getBodyHandle(), 0f, 0f, 0f, 0f,
                jointLength, hertz, dampingRatio, false)) != 0;
    }

    @Override
    public boolean createWeldJoint(String jointId, Sprite spriteA, Sprite spriteB,
            Vector2 worldAnchorPoint) {
        V2PhysicsObject objA = (V2PhysicsObject) getPhysicsObject(spriteA);
        V2PhysicsObject objB = (V2PhysicsObject) getPhysicsObject(spriteB);
        if (!alive() || objA == null || objB == null) {
            return false;
        }
        Vector2 anchor = PhysicsWorldConverter.convertCatroidToBox2dVector(worldAnchorPoint);
        toLocal(objA.readTransform(), anchor.x, anchor.y, localA);
        toLocal(objB.readTransform(), anchor.x, anchor.y, localB);
        return createJoint(jointId, objA, objB, Box2D31Bridge.nCreateWeldJoint(worldHandle,
                objA.getBodyHandle(), objB.getBodyHandle(),
                localA.x, localA.y, localB.x, localB.y, false)) != 0;
    }

    @Override
    public boolean createPulleyJoint(String jointId, Sprite spriteA, Sprite spriteB,
            Vector2 groundAnchorA, Vector2 groundAnchorB, float ratio) {
        Log.w(TAG, "Pulley joints are not supported by the Box2D 3.x backend");
        return false;
    }

    @Override
    public boolean createGearJoint(String jointId, String jointAId, String jointBId,
            float ratio) {
        Log.w(TAG, "Gear joints are not supported by the Box2D 3.x backend");
        return false;
    }

    @Override
    public void destroyJoint(String jointId) {
        if (jointId == null) {
            return;
        }
        Joint joint = joints.remove(jointId);
        if (joint != null && alive()) {
            try {
                Box2D31Bridge.nDestroyJoint(joint.handle);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void applyForce(Sprite sprite, Vector2 force, Vector2 point) {
        V2PhysicsObject object = (V2PhysicsObject) getPhysicsObject(sprite);
        if (!alive() || object == null) {
            return;
        }
        Vector2 pointB2d = worldPoint(object, point);
        Box2D31Bridge.nApplyForce(object.getBodyHandle(), force.x, force.y,
                pointB2d.x, pointB2d.y);
    }

    @Override
    public void applyImpulse(Sprite sprite, Vector2 impulse, Vector2 point) {
        V2PhysicsObject object = (V2PhysicsObject) getPhysicsObject(sprite);
        if (!alive() || object == null) {
            return;
        }
        Vector2 pointB2d = worldPoint(object, point);
        Box2D31Bridge.nApplyImpulse(object.getBodyHandle(), impulse.x, impulse.y,
                pointB2d.x, pointB2d.y);
    }


    private Vector2 worldPoint(V2PhysicsObject object, Vector2 localPoint) {
        double angle = Math.toRadians(object.getDirection());
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        return localA.set(PhysicsWorldConverter.convertNormalToBox2dCoordinate(
                object.getX() + localPoint.x * cos - localPoint.y * sin),
                PhysicsWorldConverter.convertNormalToBox2dCoordinate(
                        object.getY() + localPoint.x * sin + localPoint.y * cos));
    }

    @Override
    public void applyTorque(Sprite sprite, float torque) {
        V2PhysicsObject object = (V2PhysicsObject) getPhysicsObject(sprite);
        if (alive() && object != null) {
            Box2D31Bridge.nApplyTorque(object.getBodyHandle(), torque);
        }
    }

    @Override
    public void applyAngularImpulse(Sprite sprite, float impulse) {
        V2PhysicsObject object = (V2PhysicsObject) getPhysicsObject(sprite);
        if (alive() && object != null) {
            Box2D31Bridge.nApplyAngularImpulse(object.getBodyHandle(), impulse);
        }
    }

    @Override
    public void performRayCast(String rayId, Vector2 start, Vector2 end) {
        if (alive() && rayId != null) {
            PhysicsWorld.RayCastResult result = new PhysicsWorld.RayCastResult();
            int count = castRay(start.x, start.y, end.x, end.y);
            float bestFraction = Float.MAX_VALUE;
            for (int i = 0; i < count; i++) {
                int base = i * Box2D31Bridge.RAY_HIT_STRIDE;
                float fraction = Float.intBitsToFloat((int) rayHits[base + 1]);
                if (fraction < bestFraction) {
                    bestFraction = fraction;
                    result.hasHit = true;
                    Object data = bodyUserData.get(rayHits[base]);
                    if (data instanceof Sprite) {
                        result.hitSprite = (Sprite) data;
                    }
                    result.hitPoint.set(hitCoordinate(base + 2), hitCoordinate(base + 3));
                    result.hitNormal.set(Float.intBitsToFloat((int) rayHits[base + 4]),
                            Float.intBitsToFloat((int) rayHits[base + 5]));
                    result.hitFraction = fraction;
                }
            }
            rayCastResults.put(rayId, result);
        }
    }

    private int castRay(float startX, float startY, float endX, float endY) {
        float x = PhysicsWorldConverter.convertNormalToBox2dCoordinate(startX);
        float y = PhysicsWorldConverter.convertNormalToBox2dCoordinate(startY);
        return Box2D31Bridge.nCastRayInto(worldHandle, x, y,
                PhysicsWorldConverter.convertNormalToBox2dCoordinate(endX) - x,
                PhysicsWorldConverter.convertNormalToBox2dCoordinate(endY) - y, rayHits);
    }

    private float hitCoordinate(int index) {
        return PhysicsWorldConverter.convertBox2dToNormalCoordinate(Float.intBitsToFloat((int) rayHits[index]));
    }

    @Override
    public PhysicsWorld.RayCastResult getRayCastResult(String rayId) {
        return rayCastResults.get(rayId);
    }

    @Override
    public float castLightRay(float startX, float startY, float endX, float endY,
            Set<String> ignoredSpriteNames, float[] outHitPoint) {
        float fallback = 1f;
        if (!alive()) {
            fillLightRayFallback(outHitPoint, endX, endY);
            return fallback;
        }
        int count = castRay(startX, startY, endX, endY);
        float closestFraction = 1f;
        boolean hasHit = false;
        float hitX = endX;
        float hitY = endY;
        for (int i = 0; i < count; i++) {
            int base = i * Box2D31Bridge.RAY_HIT_STRIDE;
            Object data = bodyUserData.get(rayHits[base]);
            boolean sensor = sensorBodies.contains(rayHits[base]);
            if (PhysicsWorld.shouldIgnoreLightRayFixture(sensor, data, ignoredSpriteNames)) {
                continue;
            }
            float fraction = Float.intBitsToFloat((int) rayHits[base + 1]);
            if (!hasHit || fraction < closestFraction) {
                hasHit = true;
                closestFraction = fraction;
                hitX = hitCoordinate(base + 2);
                hitY = hitCoordinate(base + 3);
            }
        }
        if (outHitPoint != null && outHitPoint.length >= 2) {
            outHitPoint[0] = hitX;
            outHitPoint[1] = hitY;
        }
        return hasHit ? Math.max(0f, Math.min(1f, closestFraction)) : 1f;
    }

    private static void fillLightRayFallback(float[] outHitPoint, float endX, float endY) {
        if (outHitPoint != null && outHitPoint.length >= 2) {
            outHitPoint[0] = endX;
            outHitPoint[1] = endY;
        }
    }

    @Override
    public void setGravity(float x, float y) {
        gravity.set(x, y);
        if (alive()) {
            Box2D31Bridge.nSetGravity(worldHandle, x, y);
        }
    }

    @Override
    public Vector2 getGravity() {
        return new Vector2(gravity);
    }

    @Override
    public void changeLook(IPhysicsObject physicsObject, Look look) {
        if (disposed || !(physicsObject instanceof V2PhysicsObject) || physicsObject.isDisposed()) {
            return;
        }
        List<V2PhysicsObject.ShapeDesc> descs = Collections.emptyList();
        if (look != null && look.getLookData() != null && look.getLookData().getFile() != null) {
            com.badlogic.gdx.physics.box2d.Shape[] shapes =
                    PhysicsShapeBuilder.getInstance().getScaledShapes(look.getLookData(),
                            look.getSizeInUserInterfaceDimensionUnit() / 100f);
            if (shapes != null) {
                try {
                    descs = V2PhysicsObject.convertShapes(shapes);
                } finally {
                    for (com.badlogic.gdx.physics.box2d.Shape shape : shapes) {
                        if (shape != null) {
                            shape.dispose();
                        }
                    }
                }
            }
        }
        ((V2PhysicsObject) physicsObject).replaceShapes(descs);
    }

    @Override
    public IPhysicsObject getPhysicsObject(Sprite sprite) {
        Objects.requireNonNull(sprite, "sprite must not be null");
        if (disposed) {
            throw new IllegalStateException("Physics world has been disposed");
        }
        V2PhysicsObject existing = physicsObjects.get(sprite);
        return existing != null ? existing : physicsObjects.computeIfAbsent(sprite, this::createPhysicsObject);
    }

    private V2PhysicsObject createPhysicsObject(Sprite sprite) {
        V2PhysicsObject object = new V2PhysicsObject(this, sprite);
        if (object.getBodyHandle() != 0) {
            setBodyUserData(object.getBodyHandle(), sprite);
        }
        return object;
    }

    @Override
    public boolean hasPhysicsObject(Sprite sprite) {
        return sprite != null && physicsObjects.containsKey(sprite);
    }

    @Override
    public void removePhysicsObject(Sprite sprite) {
        if (sprite == null || disposed) {
            return;
        }
        V2PhysicsObject object = physicsObjects.remove(sprite);
        if (object == null) {
            return;
        }
        long handle = object.getBodyHandle();
        if (handle != 0) {
            bodyUserData.remove(handle);
            sensorBodies.remove(handle);
            joints.values().removeIf(joint -> joint.bodyA == handle || joint.bodyB == handle);
        }
        object.releaseBody();
        collisionListener.forget(sprite);
        activeHorizontalBounces.removeIf(other -> other == sprite);
        activeVerticalBounces.removeIf(other -> other == sprite);
    }

    @Override
    public Object getNativeWorld() {
        return worldHandle;
    }

    @Override
    public void bouncedOnEdge(Sprite sprite,
            PhysicsBoundaryBox.BoundaryBoxIdentifier boundaryBoxIdentifier) {
        IPhysicsObject object = physicsObjects.get(sprite);
        if (object == null) {
            return;
        }
        switch (boundaryBoxIdentifier) {
            case BBI_HORIZONTAL:
                if (activeHorizontalBounces.remove(sprite)
                        && !activeVerticalBounces.contains(sprite)) {
                    object.setIfOnEdgeBounce(false, sprite);
                    PhysicalCollision.fireBounceOffEvent(sprite, null);
                }
                break;
            case BBI_VERTICAL:
                if (activeVerticalBounces.remove(sprite)
                        && !activeHorizontalBounces.contains(sprite)) {
                    object.setIfOnEdgeBounce(false, sprite);
                    PhysicalCollision.fireBounceOffEvent(sprite, null);
                }
                break;
        }
    }
}
