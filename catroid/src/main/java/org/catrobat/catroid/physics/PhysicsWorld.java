/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.physics;

import android.util.Log;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.Body;
import com.badlogic.gdx.physics.box2d.BodyDef;
import com.badlogic.gdx.physics.box2d.BodyDef.BodyType;
import com.badlogic.gdx.physics.box2d.Box2DDebugRenderer;
import com.badlogic.gdx.physics.box2d.Fixture;
import com.badlogic.gdx.physics.box2d.Joint;
import com.badlogic.gdx.physics.box2d.RayCastCallback;
import com.badlogic.gdx.physics.box2d.Shape;
import com.badlogic.gdx.physics.box2d.World;
import com.badlogic.gdx.physics.box2d.joints.DistanceJointDef;
import com.badlogic.gdx.physics.box2d.joints.GearJoint;
import com.badlogic.gdx.physics.box2d.joints.GearJointDef;
import com.badlogic.gdx.physics.box2d.joints.PrismaticJointDef;
import com.badlogic.gdx.physics.box2d.joints.PulleyJointDef;
import com.badlogic.gdx.physics.box2d.joints.RevoluteJointDef;
import com.badlogic.gdx.physics.box2d.joints.WeldJointDef;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.danvexteam.lunoscript_annotations.LunoClass;

import org.catrobat.catroid.common.ScreenValues;
import org.catrobat.catroid.content.Look;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.XmlHeader;
import org.catrobat.catroid.physics.shapebuilder.PhysicsShapeBuilder;
import org.catrobat.catroid.sensing.CollisionGrid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

@LunoClass
public class PhysicsWorld implements IPhysicsWorld {
	static {
		GdxNativesLoader.load();
	}

	private static final String TAG = PhysicsWorld.class.getSimpleName();

	public static final short CATEGORY_NO_COLLISION = 0x0000;
	public static final short CATEGORY_BOUNDARYBOX = 0x0002;
	public static final short CATEGORY_PHYSICSOBJECT = 0x0004;

	public static final short MASK_BOUNDARYBOX = CATEGORY_PHYSICSOBJECT;
	public static final short MASK_PHYSICSOBJECT = ~CATEGORY_BOUNDARYBOX;
	public static final short MASK_TO_BOUNCE = -1;
	public static final short MASK_NO_COLLISION = 0;

	public static final float DEFAULT_ACTIVE_AREA_WIDTH_FACTOR = 3.0f;
	public static final float DEFAULT_ACTIVE_AREA_HEIGHT_FACTOR = 2.0f;

	public static final float RATIO = 10.0f;
	public static final int VELOCITY_ITERATIONS = 3;
	public static final int POSITION_ITERATIONS = 3;

	public static final Vector2 DEFAULT_GRAVITY = new Vector2(0.0f, -10.0f);
	public static final boolean IGNORE_SLEEPING_OBJECTS = true;

	public static final int STABILIZING_STEPS = 6;

	private boolean disposed = false;
	private long stepVersion;
	private World world = new World(PhysicsWorld.DEFAULT_GRAVITY, PhysicsWorld.IGNORE_SLEEPING_OBJECTS);
	private final ConcurrentHashMap<Sprite, PhysicsObject> physicsObjects = new ConcurrentHashMap<>();
	private final List<Sprite> activeVerticalBounces = Collections.synchronizedList(new ArrayList<>());
	private final List<Sprite> activeHorizontalBounces = Collections.synchronizedList(new ArrayList<>());
	private final ConcurrentHashMap<String, Joint> joints = new ConcurrentHashMap<>();
	private final PhysicsCollisionListener collisionListener = new PhysicsCollisionListener(this);

	private final float activeAreaWidthFactor;
	private final float activeAreaHeightFactor;
	private final Vector2 activeArea;
	private final Vector2 activeAreaCenter = new Vector2(0.0f, 0.0f);
	private final Vector2 gravityTemp = new Vector2();

	private Box2DDebugRenderer renderer;
	private final Object rendererLock = new Object();
	private final Matrix4 debugMatrix = new Matrix4();
	private int stabilizingSteCounter = 0;
	private PhysicsBoundaryBox boundaryBox;

	public static class RayCastResult {
		public boolean hasHit = false;
		public Sprite hitSprite = null;
		public Vector2 hitPoint = new Vector2();
		public Vector2 hitNormal = new Vector2();
		public float hitFraction = -1f;
	}
	private final Map<String, RayCastResult> rayCastResults = new ConcurrentHashMap<>();

	public PhysicsWorld(Project project) {
		this(ScreenValues.currentScreenResolution != null
				? ScreenValues.currentScreenResolution.getWidth() : 1920,
				ScreenValues.currentScreenResolution != null
						? ScreenValues.currentScreenResolution.getHeight() : 1080,
				project);
	}

	public PhysicsWorld(int width, int height, Project project) {
		Objects.requireNonNull(project, "project must not be null");
		Objects.requireNonNull(project.getXmlHeader(), "project.getXmlHeader() must not be null");
		XmlHeader xml = project.getXmlHeader();
		activeAreaWidthFactor = xml.getPhysicsWidthArea();
		activeAreaHeightFactor = xml.getPhysicsHeightArea();
		boundaryBox = new PhysicsBoundaryBox(world);
		boundaryBox.create(width, height);
		activeArea = new Vector2(width * activeAreaWidthFactor, height * activeAreaHeightFactor);
		world.setContactListener(collisionListener);
	}

	public PhysicsWorld(int width, int height) {
		activeAreaWidthFactor = DEFAULT_ACTIVE_AREA_WIDTH_FACTOR;
		activeAreaHeightFactor = DEFAULT_ACTIVE_AREA_HEIGHT_FACTOR;
		boundaryBox = new PhysicsBoundaryBox(world);
		boundaryBox.create(width, height);
		activeArea = new Vector2(width * activeAreaWidthFactor, height * activeAreaHeightFactor);
		world.setContactListener(collisionListener);
	}

	public Vector2 getActiveArea() {
		return activeArea;
	}

	public void setActiveAreaCenter(float x, float y) {
		activeAreaCenter.set(x, y);
	}

	public float getActiveAreaCenterX() {
		return activeAreaCenter.x;
	}

	public float getActiveAreaCenterY() {
		return activeAreaCenter.y;
	}

	public void setBounceOnce(Sprite sprite, PhysicsBoundaryBox.BoundaryBoxIdentifier boundaryBoxIdentifier) {
		if (physicsObjects.containsKey(sprite)) {
			PhysicsObject physicsObject = physicsObjects.get(sprite);
			physicsObject.setIfOnEdgeBounce(true, sprite);
			switch (boundaryBoxIdentifier) {
				case BBI_HORIZONTAL:
					activeHorizontalBounces.add(sprite);
					break;
				case BBI_VERTICAL:
					activeVerticalBounces.add(sprite);
					break;
			}
		}
	}

	private float accumulator = 0.0f;
	private static final float FIXED_TIMESTEP = 1.0f / 60.0f;
	private static final float MAX_FRAME_TIME = 1.0f / 30.0f;

	long stepVersion() {
		return stepVersion;
	}

	public void step(float deltaTime) {
		if (disposed) {
			return;
		}
		accumulator += Math.min(deltaTime, MAX_FRAME_TIME);
		if (accumulator > MAX_FRAME_TIME * 5) {
			accumulator = MAX_FRAME_TIME * 5;
		}
		while (accumulator >= FIXED_TIMESTEP) {
			try {
				world.step(FIXED_TIMESTEP, PhysicsWorld.VELOCITY_ITERATIONS, PhysicsWorld.POSITION_ITERATIONS);
			} catch (Exception exception) {
				Log.e(TAG, "Box2D step exception: " + Log.getStackTraceString(exception));
			} finally {
				stepVersion++;
				CollisionGrid.physicsStepped();
			}
			accumulator -= FIXED_TIMESTEP;
		}
		collisionListener.flushDeferredEvents();
	}

	public void dispose() {
		if (disposed) return;
		disposed = true;

		world.setContactListener(null);
		collisionListener.clear();
		rayCastResults.clear();
		// World.dispose owns all remaining native bodies and joints.
		joints.clear();
		for (PhysicsObject obj : physicsObjects.values()) {
			obj.detachBody();
		}
		physicsObjects.clear();
		activeVerticalBounces.clear();
		activeHorizontalBounces.clear();
		boundaryBox = null;
		world.dispose();
		world = null;
		if (renderer != null) {
			renderer.dispose();
			renderer = null;
		}
	}

	public void render(Matrix4 perspectiveMatrix) {
		if (disposed) {
			return;
		}
		if (renderer == null) {
			synchronized (rendererLock) {
				if (renderer == null) {
					renderer = new Box2DDebugRenderer(PhysicsDebugSettings.Render.RENDER_BODIES,
							PhysicsDebugSettings.Render.RENDER_JOINTS, PhysicsDebugSettings.Render.RENDER_AABB,
							PhysicsDebugSettings.Render.RENDER_INACTIVE_BODIES, PhysicsDebugSettings.Render.RENDER_VELOCITIES,
							PhysicsDebugSettings.Render.RENDER_CONTACTS);
				}
			}
		}
		debugMatrix.set(perspectiveMatrix).scl(PhysicsWorld.RATIO);
		renderer.render(world, debugMatrix);
	}

	public boolean createPrismaticJoint(String jointId, Sprite spriteA, Sprite spriteB, Vector2 worldAnchor, Vector2 worldAxis) {
		if (jointId == null || jointId.isEmpty() || joints.containsKey(jointId)) return false;
		PhysicsObject objA = getPhysicsObject(spriteA);
		PhysicsObject objB = getPhysicsObject(spriteB);
		if (objA == null || objB == null) return false;

		PrismaticJointDef jointDef = new PrismaticJointDef();
		jointDef.initialize(objA.body, objB.body, PhysicsWorldConverter.convertCatroidToBox2dVector(worldAnchor), PhysicsWorldConverter.convertCatroidToBox2dVector(worldAxis));
		jointDef.collideConnected = false;

		Joint joint = world.createJoint(jointDef);
		joints.put(jointId, joint);
		return true;
	}

	public boolean createRevoluteJoint(String jointId, Sprite spriteA, Sprite spriteB, Vector2 worldAnchorPoint) {
		if (jointId == null || jointId.isEmpty() || joints.containsKey(jointId)) return false;

		PhysicsObject objA = getPhysicsObject(spriteA);
		PhysicsObject objB = getPhysicsObject(spriteB);
		if (objA == null || objB == null) return false;

		RevoluteJointDef jointDef = new RevoluteJointDef();
		Vector2 box2dAnchor = PhysicsWorldConverter.convertCatroidToBox2dVector(worldAnchorPoint);
		jointDef.initialize(objA.body, objB.body, box2dAnchor);
		jointDef.collideConnected = false;

		Joint joint = world.createJoint(jointDef);
		joints.put(jointId, joint);
		return true;
	}

	public boolean createDistanceJoint(String jointId, Sprite spriteA, Sprite spriteB, Float length, Float frequency, Float damping) {
		if (jointId == null || jointId.isEmpty() || joints.containsKey(jointId)) return false;

		PhysicsObject objA = getPhysicsObject(spriteA);
		PhysicsObject objB = getPhysicsObject(spriteB);
		if (objA == null || objB == null) return false;

		DistanceJointDef jointDef = new DistanceJointDef();
		jointDef.initialize(objA.body, objB.body, objA.body.getWorldCenter(), objB.body.getWorldCenter());
		jointDef.collideConnected = false;

		if (length != null) {
			jointDef.length = PhysicsWorldConverter.convertNormalToBox2dCoordinate(length);
		}
		if (frequency != null) {
			jointDef.frequencyHz = frequency;
		}
		if (damping != null) {
			jointDef.dampingRatio = damping;
		}

		Joint joint = world.createJoint(jointDef);
		joints.put(jointId, joint);
		return true;
	}

	public boolean createWeldJoint(String jointId, Sprite spriteA, Sprite spriteB, Vector2 worldAnchorPoint) {
		if (jointId == null || jointId.isEmpty() || joints.containsKey(jointId)) return false;

		PhysicsObject objA = getPhysicsObject(spriteA);
		PhysicsObject objB = getPhysicsObject(spriteB);
		if (objA == null || objB == null) return false;

		WeldJointDef jointDef = new WeldJointDef();
		Vector2 box2dAnchor = PhysicsWorldConverter.convertCatroidToBox2dVector(worldAnchorPoint);
		jointDef.initialize(objA.body, objB.body, box2dAnchor);
		jointDef.collideConnected = false;

		Joint joint = world.createJoint(jointDef);
		joints.put(jointId, joint);
		return true;
	}

	public boolean createPulleyJoint(String jointId, Sprite spriteA, Sprite spriteB, Vector2 groundAnchorA, Vector2 groundAnchorB, float ratio) {
		if (jointId == null || jointId.isEmpty() || joints.containsKey(jointId)) return false;

		PhysicsObject objA = getPhysicsObject(spriteA);
		PhysicsObject objB = getPhysicsObject(spriteB);
		if (objA == null || objB == null) return false;

		PulleyJointDef jointDef = new PulleyJointDef();
		Vector2 gAnchorA_b2d = PhysicsWorldConverter.convertCatroidToBox2dVector(groundAnchorA);
		Vector2 gAnchorB_b2d = PhysicsWorldConverter.convertCatroidToBox2dVector(groundAnchorB);
		Vector2 anchorA_b2d = objA.body.getWorldCenter();
		Vector2 anchorB_b2d = objB.body.getWorldCenter();

		jointDef.initialize(objA.body, objB.body, gAnchorA_b2d, gAnchorB_b2d, anchorA_b2d, anchorB_b2d, ratio);
		jointDef.collideConnected = false;

		Joint joint = world.createJoint(jointDef);
		joints.put(jointId, joint);
		return true;
	}

	public boolean createGearJoint(String jointId, String jointAId, String jointBId, float ratio) {
		if (jointId == null || jointId.isEmpty() || joints.containsKey(jointId)) {
			return false;
		}

		Joint jointA = joints.get(jointAId);
		Joint jointB = joints.get(jointBId);

		if (jointA == null || jointB == null) {
			Log.e(TAG, "Cannot create GearJoint: one of the child joints was not found.");
			return false;
		}

		GearJointDef jointDef = new GearJointDef();
		jointDef.joint1 = jointA;
		jointDef.joint2 = jointB;

		Body a1 = jointA.getBodyA(), a2 = jointA.getBodyB();
		Body b1 = jointB.getBodyA(), b2 = jointB.getBodyB();
		Body common, uniqueA, uniqueB;
		if (a1 == b1 || a1 == b2) {
			common = a1;
			uniqueA = a2;
		} else if (a2 == b1 || a2 == b2) {
			common = a2;
			uniqueA = a1;
		} else {
			Log.e(TAG, "Cannot create GearJoint: joints do not share a common body.");
			return false;
		}
		if (b1 == common) {
			uniqueB = b2;
		} else {
			uniqueB = b1;
		}
		jointDef.bodyA = uniqueA;
		jointDef.bodyB = uniqueB;

		jointDef.ratio = ratio;

		Joint joint = world.createJoint(jointDef);
		joints.put(jointId, joint);
		return true;
	}

	public void destroyJoint(String jointId) {
		Joint joint = jointId == null ? null : joints.remove(jointId);
		if (joint == null) {
			return;
		}
		if (!(joint instanceof GearJoint)) {
			removeDependentGears(joint);
		}
		world.destroyJoint(joint);
	}

	private void removeDependentGears(Joint joint) {
		for (Map.Entry<String, Joint> entry : joints.entrySet()) {
			if (entry.getValue() instanceof GearJoint) {
				GearJoint gear = (GearJoint) entry.getValue();
				if (gear.getJoint1() == joint || gear.getJoint2() == joint) {
					destroyJoint(entry.getKey());
				}
			}
		}
	}

	public void applyForce(Sprite sprite, Vector2 force, Vector2 point) {
		PhysicsObject obj = getPhysicsObject(sprite);
		if (obj.body.getType() == BodyType.StaticBody) {
			Log.w(TAG, "Cannot apply force to static body");
			return;
		}
		if (obj.body.getWorld() == null) return;
		obj.body.applyForce(force, obj.body.getWorldPoint(PhysicsWorldConverter.convertCatroidToBox2dVector(point)), true);
	}

	public void applyImpulse(Sprite sprite, Vector2 impulse, Vector2 point) {
		PhysicsObject obj = getPhysicsObject(sprite);
		if (obj.body.getType() == BodyType.StaticBody) {
			Log.w(TAG, "Cannot apply impulse to static body");
			return;
		}
		if (obj.body.getWorld() == null) return;
		obj.body.applyLinearImpulse(impulse, obj.body.getWorldPoint(PhysicsWorldConverter.convertCatroidToBox2dVector(point)), true);
	}

	public void applyTorque(Sprite sprite, float torque) {
		PhysicsObject obj = getPhysicsObject(sprite);
		if (obj.body.getType() == BodyType.StaticBody) {
			Log.w(TAG, "Cannot apply torque to static body");
			return;
		}
		if (obj.body.getWorld() == null) return;
		obj.body.applyTorque(torque, true);
	}

	public void applyAngularImpulse(Sprite sprite, float impulse) {
		PhysicsObject obj = getPhysicsObject(sprite);
		if (obj.body.getType() == BodyType.StaticBody) {
			Log.w(TAG, "Cannot apply angular impulse to static body");
			return;
		}
		if (obj.body.getWorld() == null) return;
		obj.body.applyAngularImpulse(impulse, true);
	}

	private static class SpriteRayCastCallback implements RayCastCallback {
		RayCastResult result;

		@Override
		public float reportRayFixture(Fixture fixture, Vector2 point, Vector2 normal, float fraction) {
			if (fraction < result.hitFraction || !result.hasHit) {
				result.hasHit = true;
				Object userData = fixture.getBody().getUserData();
				if (userData instanceof Sprite) {
					result.hitSprite = (Sprite) userData;
				}
				PhysicsWorldConverter.convertBox2dToNormalVector(point, result.hitPoint);
				result.hitNormal.set(normal);
				result.hitFraction = fraction;
			}
			return fraction;
		}
	}

	private final SpriteRayCastCallback spriteRay = new SpriteRayCastCallback();

	public void performRayCast(String rayId, Vector2 start, Vector2 end) {
		if (disposed) {
			return;
		}
		spriteRay.result = new RayCastResult();
		try {
			world.rayCast(spriteRay, PhysicsWorldConverter.convertNormalToBox2dCoordinate(start.x),
					PhysicsWorldConverter.convertNormalToBox2dCoordinate(start.y),
					PhysicsWorldConverter.convertNormalToBox2dCoordinate(end.x),
					PhysicsWorldConverter.convertNormalToBox2dCoordinate(end.y));
			rayCastResults.put(rayId, spriteRay.result);
		} finally {
			spriteRay.result = null;
		}
	}

	public RayCastResult getRayCastResult(String rayId) {
		return rayCastResults.get(rayId);
	}

	public static boolean shouldIgnoreLightRayFixture(boolean sensor, Object bodyUserData,
			java.util.Set<String> ignoredSpriteNames) {
		if (sensor) {
			return true;
		}
		if (bodyUserData instanceof Sprite && ignoredSpriteNames != null
				&& ignoredSpriteNames.contains(((Sprite) bodyUserData).getName())) {
			return true;
		}
		return false;
	}

	private static class LightRayCallback implements RayCastCallback {
		float closestFraction = 1f;
		boolean hasHit;
		final Vector2 hitPoint = new Vector2();
		java.util.Set<String> ignoredSpriteNames;

		void reset(java.util.Set<String> ignoredSpriteNames) {
			this.closestFraction = 1f;
			this.hasHit = false;
			this.hitPoint.set(0f, 0f);
			this.ignoredSpriteNames = ignoredSpriteNames;
		}

		@Override
		public float reportRayFixture(Fixture fixture, Vector2 point, Vector2 normal, float fraction) {
			if (shouldIgnoreLightRayFixture(fixture.isSensor(), fixture.getBody().getUserData(),
					ignoredSpriteNames)) {
				return -1f;
			}
			if (!hasHit || fraction < closestFraction) {
				hasHit = true;
				closestFraction = fraction;
				hitPoint.set(point);
			}
			return fraction;
		}
	}

	private final LightRayCallback lightRayCallback = new LightRayCallback();
	private final Vector2 lightRayStart = new Vector2();
	private final Vector2 lightRayEnd = new Vector2();
	private final Vector2 lightRayHitNormal = new Vector2();

	public float castLightRay(float startX, float startY, float endX, float endY,
			java.util.Set<String> ignoredSpriteNames, float[] outHitPoint) {
		if (disposed) {
			return 1f;
		}
		LightRayCallback callback = lightRayCallback;
		callback.reset(ignoredSpriteNames);
		try {
			lightRayStart.set(startX, startY);
			PhysicsWorldConverter.convertCatroidToBox2dVector(lightRayStart, lightRayStart);
			lightRayEnd.set(endX, endY);
			PhysicsWorldConverter.convertCatroidToBox2dVector(lightRayEnd, lightRayEnd);
			world.rayCast(callback, lightRayStart, lightRayEnd);
		} catch (Exception e) {
			return 1f;
		} finally {
			callback.ignoredSpriteNames = null;
		}
		if (outHitPoint != null && outHitPoint.length >= 2) {
			if (callback.hasHit) {
				PhysicsWorldConverter.convertBox2dToNormalVector(callback.hitPoint, lightRayHitNormal);
				outHitPoint[0] = lightRayHitNormal.x;
				outHitPoint[1] = lightRayHitNormal.y;
			} else {
				outHitPoint[0] = endX;
				outHitPoint[1] = endY;
			}
		}
		return callback.hasHit ? Math.max(0f, Math.min(1f, callback.closestFraction)) : 1f;
	}

	public void setGravity(float x, float y) {
		gravityTemp.set(x, y);
		if (!disposed) {
			world.setGravity(gravityTemp);
		}
	}

	public Vector2 getGravity() {
		return disposed ? gravityTemp : world.getGravity();
	}

	@Override
	public void changeLook(IPhysicsObject physicsObject, Look look) {
		if (disposed || physicsObject.isDisposed()) {
			return;
		}
		Shape[] shapes = null;
		if (look.getLookData() != null && look.getLookData().getFile() != null) {
			shapes = PhysicsShapeBuilder.getInstance().getScaledShapes(look.getLookData(),
					look.getSizeInUserInterfaceDimensionUnit() / 100f);
		}
		physicsObject.setShape(shapes);
	}

	public PhysicsObject getPhysicsObject(Sprite sprite) {
		Objects.requireNonNull(sprite, "sprite must not be null");
		if (disposed) {
			throw new IllegalStateException("Physics world has been disposed");
		}
		PhysicsObject existing = physicsObjects.get(sprite);
		return existing != null ? existing : physicsObjects.computeIfAbsent(sprite, this::createPhysicsObject);
	}

	public boolean hasPhysicsObject(Sprite sprite) {
		return sprite != null && physicsObjects.containsKey(sprite);
	}

	@Override
	public void removePhysicsObject(Sprite sprite) {
		if (sprite == null || disposed) {
			return;
		}
		PhysicsObject object = physicsObjects.remove(sprite);
		if (object == null) {
			return;
		}
		Body body = object.body;
		if (!joints.isEmpty() && body.getJointList().size > 0) {
			// Gear joints can reference this body only through the shared anchor.
			for (Map.Entry<String, Joint> entry : joints.entrySet()) {
				if (entry.getValue() instanceof GearJoint) {
					GearJoint gear = (GearJoint) entry.getValue();
					if (attachedTo(gear.getJoint1(), body) || attachedTo(gear.getJoint2(), body)) {
						destroyJoint(entry.getKey());
					}
				}
			}
			joints.values().removeIf(joint -> attachedTo(joint, body));
		}
		object.releaseBody();
		collisionListener.forget(sprite);
		activeHorizontalBounces.removeIf(other -> other == sprite);
		activeVerticalBounces.removeIf(other -> other == sprite);
	}

	private static boolean attachedTo(Joint joint, Body body) {
		for (int i = 0; i < body.getJointList().size; i++) {
			if (body.getJointList().get(i).joint == joint) {
				return true;
			}
		}
		return false;
	}

	public World getWorld() {
		return world;
	}

	@Override
	public Object getNativeWorld() {
		return disposed ? null : world;
	}

	private PhysicsObject createPhysicsObject(Sprite sprite) {
		BodyDef bodyDef = new BodyDef();
		bodyDef.type = BodyType.DynamicBody;
		bodyDef.allowSleep = false;
		bodyDef.fixedRotation = false;
		Body body = world.createBody(bodyDef);
		Objects.requireNonNull(body, "Box2D body creation failed");
		return new PhysicsObject(body, sprite, this);
	}

	public void bouncedOnEdge(Sprite sprite, PhysicsBoundaryBox.BoundaryBoxIdentifier boundaryBoxIdentifier) {
		if (physicsObjects.containsKey(sprite)) {
			PhysicsObject physicsObject = physicsObjects.get(sprite);
			switch (boundaryBoxIdentifier) {
				case BBI_HORIZONTAL:
					if (activeHorizontalBounces.remove(sprite) && !activeVerticalBounces.contains(sprite)) {
						physicsObject.setIfOnEdgeBounce(false, sprite);
						PhysicalCollision.fireBounceOffEvent(sprite, null);
					}
					break;
				case BBI_VERTICAL:
					if (activeVerticalBounces.remove(sprite) && !activeHorizontalBounces.contains(sprite)) {
						physicsObject.setIfOnEdgeBounce(false, sprite);
						PhysicalCollision.fireBounceOffEvent(sprite, null);
					}
					break;
			}
		}
	}
}
