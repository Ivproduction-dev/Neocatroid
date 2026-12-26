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

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.Body;
import com.badlogic.gdx.physics.box2d.BodyDef.BodyType;
import com.badlogic.gdx.physics.box2d.CircleShape;
import com.badlogic.gdx.physics.box2d.Filter;
import com.badlogic.gdx.physics.box2d.Fixture;
import com.badlogic.gdx.physics.box2d.FixtureDef;
import com.badlogic.gdx.physics.box2d.PolygonShape;
import com.badlogic.gdx.physics.box2d.Shape;
import com.badlogic.gdx.physics.box2d.Transform;
import com.badlogic.gdx.utils.Array;
import com.danvexteam.lunoscript_annotations.LunoClass;

import org.catrobat.catroid.content.Sprite;

import java.util.Arrays;

import androidx.annotation.VisibleForTesting;

	@LunoClass
public class PhysicsObject implements IPhysicsObject {

	public void dispose() {
		if (body == null) {
			return;
		}
		if (owner != null) {
			owner.removePhysicsObject(sprite);
		} else {
			releaseBody();
		}
	}

	void releaseBody() {
		if (body != null) {
			body.getWorld().destroyBody(body);
			detachBody();
		}
	}

	void detachBody() {
		// libGDX pools Body instances. A stale action must never operate on the next clone.
		body = null;
		sprite = null;
		disposeShapes();
	}

	@Override
	public boolean isDisposed() {
		return body == null;
	}

	private void disposeShapes() {
		if (shapes != null) {
			for (Shape shape : shapes) {
				if (shape != null) {
					shape.dispose();
				}
			}
			shapes = null;
			fixtureDef.shape = null;
		}
	}

	public enum Type {
		DYNAMIC, FIXED, NONE
	}

	public static final float DEFAULT_DENSITY = 1.0f;
	public static final float DEFAULT_FRICTION = 0.2f;
	public static final float MAX_FRICTION = 1.0f;
	public static final float MIN_FRICTION = 0.0f;
	public static final float MIN_DENSITY = 0.0001f;
	public static final float MIN_BOUNCE_FACTOR = 0.0f;
	public static final float DEFAULT_BOUNCE_FACTOR = 0.8f;
	public static final float DEFAULT_MASS = 1.0f;
	public static final float MIN_MASS = 0.000001f;

	private short collisionMaskRecord = 0;
	private short categoryMaskRecord = PhysicsWorld.CATEGORY_PHYSICSOBJECT;
	private boolean nonCollidingActive = false;

	Body body;
	private final PhysicsWorld owner;
	private Sprite sprite;
	private final Vector2 position = new Vector2();
	private float radians;
	private long positionStep = -1;
	private long angleStep = -1;
	private final FixtureDef fixtureDef = new FixtureDef();
	private Shape[] shapes;
	private Type type;
	private float mass;
	private float circumference;
	private boolean ifOnEdgeBounce = false;

	private Vector2 bodyAabbLowerLeft;
	private Vector2 bodyAabbUpperRight;
	private Vector2 fixtureAabbLowerLeft;
	private Vector2 fixtureAabbUpperRight;
	private Vector2 tmpVertice;

	private final Vector2 velocity = new Vector2();
	private float rotationSpeed = 0;
	private float gravityScale = 0;
	private Type savedType = Type.NONE;

	public PhysicsObject(Body b, Sprite sprite) {
		this(b, sprite, null);
	}

	PhysicsObject(Body b, Sprite sprite, PhysicsWorld owner) {
		this.owner = owner;
		this.sprite = sprite;
		body = b;
		body.setUserData(sprite);
		mass = PhysicsObject.DEFAULT_MASS;
		fixtureDef.density = PhysicsObject.DEFAULT_DENSITY;
		fixtureDef.friction = PhysicsObject.DEFAULT_FRICTION;
		fixtureDef.restitution = PhysicsObject.DEFAULT_BOUNCE_FACTOR;
		bodyAabbLowerLeft = new Vector2();
		bodyAabbUpperRight = new Vector2();
		fixtureAabbLowerLeft = new Vector2();
		fixtureAabbUpperRight = new Vector2();
		tmpVertice = new Vector2();
		setType(Type.NONE);
	}

	@Override
	public void copyTo(IPhysicsObject destination) {
		destination.setType(this.getType());
		destination.setPosition(this.getPosition());
		destination.setDirection(this.getDirection());
		destination.setMass(this.getMass());
		destination.setRotationSpeed(this.getRotationSpeed());
		destination.setBounceFactor(this.getBounceFactor());
		destination.setFriction(this.getFriction());
		destination.setVelocity(this.getVelocity());
		if (this.shapes != null) {
			destination.setShape(cloneShapes(this.shapes));
		}
	}

	private Shape[] cloneShapes(Shape[] source) {
		if (source == null) {
			return null;
		}
		Shape[] cloned = new Shape[source.length];
		for (int i = 0; i < source.length; i++) {
			Shape s = source[i];
			if (s instanceof CircleShape) {
				CircleShape srcCircle = (CircleShape) s;
				CircleShape circle = new CircleShape();
				circle.setPosition(srcCircle.getPosition());
				circle.setRadius(srcCircle.getRadius());
				cloned[i] = circle;
			} else if (s instanceof PolygonShape) {
				PolygonShape srcPoly = (PolygonShape) s;
				PolygonShape poly = new PolygonShape();
				int vertexCount = srcPoly.getVertexCount();
				float[] vertices = new float[vertexCount * 2];
				Vector2 vertex = new Vector2();
				for (int j = 0; j < vertexCount; j++) {
					srcPoly.getVertex(j, vertex);
					vertices[j * 2] = vertex.x;
					vertices[j * 2 + 1] = vertex.y;
				}
				poly.set(vertices);
				cloned[i] = poly;
			} else {
				cloned[i] = s;
			}
		}
		return cloned;
	}

	public void setShape(Shape[] shapes) {
		setShape((Object) shapes);
	}

	@Override
	public void setShape(Object shapes) {
		if (body == null) {
			return;
		}
		disposeShapes();

		Shape[] shapeArray = shapes instanceof Shape[] ? (Shape[]) shapes : null;
		if (shapeArray != null) {
			this.shapes = Arrays.copyOf(shapeArray, shapeArray.length);
		} else {
			this.shapes = null;
		}

		while (body.getFixtureList().size > 0) {
			Fixture oldFixture = body.getFixtureList().first();
			body.destroyFixture(oldFixture);
		}

		if (shapeArray != null) {
			for (Shape tempShape : shapeArray) {
				fixtureDef.shape = tempShape;
				body.createFixture(fixtureDef);
			}
		}

		setMass(mass);
		calculateCircumference();
	}

	public void setLinearDamping(float damping) {
		if (body == null) return;
		if (damping < 0) damping = 0;
		body.setLinearDamping(damping);
	}

	public void setAngularDamping(float damping) {
		if (body == null) return;
		if (damping < 0) damping = 0;
		body.setAngularDamping(damping);
	}

	private void calculateCircumference() {
		if (body.getFixtureList().size == 0) {
			circumference = 0;
			return;
		}
		circumference = PhysicsWorldConverter.convertNormalToBox2dCoordinate(getBoundaryBoxDimensions().len() / 2.0f);
	}

	public Type getType() {
		return type;
	}

	public void setType(Type type) {
		if (this.type == type || body == null) {
			return;
		}
		this.type = type;

		if (body.isBullet()) {
			body.setBullet(false);
		}

		switch (type) {
			case DYNAMIC:
				body.setType(BodyType.DynamicBody);
				body.setGravityScale(1.0f);
				body.setBullet(true);
				setMass(mass);
				collisionMaskRecord = PhysicsWorld.MASK_PHYSICSOBJECT;
				nonCollidingActive = false;
				break;
			case FIXED:
				body.setType(BodyType.StaticBody);
				body.setGravityScale(0.0f);
				collisionMaskRecord = PhysicsWorld.MASK_PHYSICSOBJECT;
				nonCollidingActive = false;
				break;
			case NONE:
				body.setType(BodyType.StaticBody);
				body.setGravityScale(0.0f);
				collisionMaskRecord = PhysicsWorld.MASK_NO_COLLISION;
				nonCollidingActive = true;
				break;
		}
		calculateCircumference();
		setCollisionBits(categoryMaskRecord, collisionMaskRecord);
	}

	private Vector2 readPosition() {
		if (body != null && (owner == null || positionStep != owner.stepVersion())) {
			position.set(body.getPosition());
			if (owner != null) {
				positionStep = owner.stepVersion();
			}
		}
		return position;
	}

	private float readAngle() {
		// Transform.getRotation() wraps at +/- pi. getAngle() preserves whole turns.
		if (body != null && (owner == null || angleStep != owner.stepVersion())) {
			radians = body.getAngle();
			if (owner != null) {
				angleStep = owner.stepVersion();
			}
		}
		return radians;
	}

	private void setTransform(float x, float y, float angle) {
		if (body != null) {
			body.setTransform(x, y, angle);
			positionStep = -1;
			angleStep = -1;
			if (sprite != null && sprite.look instanceof PhysicsLook) {
				sprite.look.markCollisionDirty();
			}
		}
	}

	public float getDirection() {
		return PhysicsWorldConverter.convertBox2dToNormalAngle(readAngle());
	}

	public void setDirection(float degrees) {
		Vector2 current = readPosition();
		setTransform(current.x, current.y, PhysicsWorldConverter.convertNormalToBox2dAngle(degrees));
	}

	public float getX() {
		return PhysicsWorldConverter.convertBox2dToNormalCoordinate(readPosition().x);
	}

	public float getY() {
		return PhysicsWorldConverter.convertBox2dToNormalCoordinate(readPosition().y);
	}

	public Vector2 getMassCenter() {
		return body == null ? new Vector2() : body.getWorldCenter();
	}

	@Override
	public void readMassCenter(Vector2 out) {
		out.set(getMassCenter());
	}

	public float getCircumference() {
		return PhysicsWorldConverter.convertBox2dToNormalCoordinate(circumference);
	}

	public Vector2 getPosition() {
		return PhysicsWorldConverter.convertBox2dToNormalVector(readPosition());
	}

	public void setX(float x) {
		setTransform(PhysicsWorldConverter.convertNormalToBox2dCoordinate(x), readPosition().y, readAngle());
	}

	public void setY(float y) {
		setTransform(readPosition().x, PhysicsWorldConverter.convertNormalToBox2dCoordinate(y), readAngle());
	}

	public void setPosition(float x, float y) {
		x = PhysicsWorldConverter.convertNormalToBox2dCoordinate(x);
		y = PhysicsWorldConverter.convertNormalToBox2dCoordinate(y);
		setTransform(x, y, readAngle());
	}

	public void setPosition(Vector2 position) {
		setPosition(position.x, position.y);
	}

	public float getRotationSpeed() {
		return body == null ? 0f : (float) Math.toDegrees(body.getAngularVelocity());
	}

	public void setRotationSpeed(float degreesPerSecond) {
		setAngularVelocity((float) Math.toRadians(degreesPerSecond));
	}

	public Vector2 getVelocity() {
		Vector2 result = new Vector2();
		readVelocity(result);
		return result;
	}

	@Override
	public void readVelocity(Vector2 out) {
		if (body == null) {
			out.setZero();
		} else {
			PhysicsWorldConverter.convertBox2dToNormalVector(body.getLinearVelocity(), out);
		}
	}

	public void setVelocity(float x, float y) {
		if (body == null) return;
		body.setLinearVelocity(PhysicsWorldConverter.convertNormalToBox2dCoordinate(x),
				PhysicsWorldConverter.convertNormalToBox2dCoordinate(y));
	}

	public void setVelocity(Vector2 velocity) {
		setVelocity(velocity.x, velocity.y);
	}

	public void setAngularVelocity(float radiansPerSecond) {
		if (body != null) body.setAngularVelocity(radiansPerSecond);
	}

	public void setBullet(boolean bullet) {
		if (body != null) body.setBullet(bullet);
	}

	public void setFixedRotation(boolean fixed) {
		if (body != null) body.setFixedRotation(fixed);
	}

	public void setGravityScale(float scale) {
		if (body != null) body.setGravityScale(scale);
	}

	public float getGravityScale() {
		return body == null ? 0f : body.getGravityScale();
	}

	public void setSensor(boolean sensor) {
		if (body == null) return;
		for (com.badlogic.gdx.physics.box2d.Fixture fixture : body.getFixtureList()) {
			fixture.setSensor(sensor);
		}
	}

	public float getMass() {
		return this.mass;
	}

	public float getBounceFactor() {
		return this.fixtureDef.restitution;
	}

	public void setMass(float mass) {
		this.mass = Math.max(mass, PhysicsObject.MIN_MASS);

		if (body == null || type == Type.FIXED || type == Type.NONE) {
			return;
		}

		float area = 0f;
		for (Fixture fixture : body.getFixtureList()) {
			area += PhysicsWorldConverter.computeShapeArea(fixture.getShape());
		}
		if (area <= 0) {
			return;
		}
		float density = this.mass / area;
		setDensity(density);
	}

	@VisibleForTesting
	public void setDensity(float density) {
		if (body == null) return;
		if (density < MIN_DENSITY) {
			density = PhysicsObject.MIN_DENSITY;
		}
		fixtureDef.density = density;
		for (Fixture fixture : body.getFixtureList()) {
			fixture.setDensity(density);
		}
		body.resetMassData();
	}

	public float getFriction() {
		return fixtureDef.friction;
	}

	public void setFriction(float friction) {
		if (body == null) return;
		if (friction < MIN_FRICTION) {
			friction = MIN_FRICTION;
		}
		if (friction > MAX_FRICTION) {
			friction = MAX_FRICTION;
		}

		fixtureDef.friction = friction;
		for (Fixture fixture : body.getFixtureList()) {
			fixture.setFriction(friction);
		}
	}

	public void setBounceFactor(float bounceFactor) {
		if (body == null) return;
		if (bounceFactor < MIN_BOUNCE_FACTOR) {
			bounceFactor = MIN_BOUNCE_FACTOR;
		}
		fixtureDef.restitution = bounceFactor;
		for (Fixture fixture : body.getFixtureList()) {
			fixture.setRestitution(bounceFactor);
		}
	}

	public void setIfOnEdgeBounce(boolean bounce, Sprite sprite) {
		if (body == null || ifOnEdgeBounce == bounce) {
			return;
		}
		ifOnEdgeBounce = bounce;

		short maskBits;
		if (bounce) {
			maskBits = PhysicsWorld.MASK_TO_BOUNCE;
			body.setUserData(sprite);
		} else {
			maskBits = PhysicsWorld.MASK_PHYSICSOBJECT;
		}

		setCollisionBits(categoryMaskRecord, maskBits);
	}

	protected void setCollisionBits(short categoryBits, short maskBits) {
		setCollisionBits(categoryBits, maskBits, true);
	}

	protected void setCollisionBits(short categoryBits, short maskBits, boolean updateState) {
		if (body == null) return;
		fixtureDef.filter.categoryBits = categoryBits;
		fixtureDef.filter.maskBits = maskBits;

		for (Fixture fixture : body.getFixtureList()) {
			Filter filter = fixture.getFilterData();
			filter.categoryBits = categoryBits;
			filter.maskBits = maskBits;
			fixture.setFilterData(filter);
		}

		if (updateState) {
			updateNonCollidingState();
		}
	}

	private void updateNonCollidingState() {
		if (body.getUserData() != null && body.getUserData() instanceof Sprite) {
			Object look = ((Sprite) body.getUserData()).look;
			if (look != null && look instanceof PhysicsLook) {
				PhysicsLook physicsLook = (PhysicsLook) look;
				if (physicsLook.isPhysicsObject(this)) {
					physicsLook.setNonColliding(isNonColliding());
				}
			}
		}
	}

	public void getBoundaryBox(Vector2 lowerLeft, Vector2 upperRight) {
		calculateAabb();
		PhysicsWorldConverter.convertBox2dToNormalVector(bodyAabbLowerLeft, lowerLeft);
		PhysicsWorldConverter.convertBox2dToNormalVector(bodyAabbUpperRight, upperRight);
	}

	public Vector2 getBoundaryBoxDimensions() {
		calculateAabb();
		float aabbWidth = PhysicsWorldConverter.convertBox2dToNormalCoordinate(Math.abs(bodyAabbUpperRight.x - bodyAabbLowerLeft.x)) + 1.0f;
		float aabbHeight = PhysicsWorldConverter.convertBox2dToNormalCoordinate(Math.abs(bodyAabbUpperRight.y - bodyAabbLowerLeft.y)) + 1.0f;
		return new Vector2(aabbWidth, aabbHeight);
	}

	public void activateHangup() {
		readVelocity(velocity);
		rotationSpeed = getRotationSpeed();
		gravityScale = getGravityScale();

		setGravityScale(0);
		setVelocity(0, 0);
		setRotationSpeed(0);
	}

	public void deactivateHangup(boolean record) {
		if (record) {
			setGravityScale(gravityScale);
			setVelocity(velocity.x, velocity.y);
			setRotationSpeed(rotationSpeed);
		} else {
			setGravityScale(gravityScale);
		}
	}

	public void activateNonColliding(boolean updateState) {
		nonCollidingActive = true;
		setCollisionBits(categoryMaskRecord, PhysicsWorld.MASK_NO_COLLISION, updateState);
	}

	public void deactivateNonColliding(boolean record, boolean updateState) {
		if (record) {
			nonCollidingActive = false;
			setCollisionBits(categoryMaskRecord, collisionMaskRecord, updateState);
		}
	}

	public void setCollisionMaskRecord(short mask) {
		collisionMaskRecord = mask;
		nonCollidingActive = mask == PhysicsWorld.MASK_NO_COLLISION;
	}

	public void activateFixed() {
		savedType = getType();
		setType(Type.FIXED);
	}

	public void deactivateFixed(boolean record) {
		if (record) {
			setType(savedType);
		}
	}

	public boolean isNonColliding() {
		return nonCollidingActive;
	}

	private void calculateAabb() {
		if (body == null || body.getFixtureList().size == 0) {
			bodyAabbLowerLeft.setZero();
			bodyAabbUpperRight.setZero();
			return;
		}
		bodyAabbLowerLeft.set(Float.MAX_VALUE, Float.MAX_VALUE);
		bodyAabbUpperRight.set(-Float.MAX_VALUE, -Float.MAX_VALUE);
		Transform transform = body.getTransform();
		Array<Fixture> fixtures = body.getFixtureList();
		for (int i = 0; i < fixtures.size; i++) {
			Fixture fixture = fixtures.get(i);
			calculateAabb(fixture, transform);
		}
	}

	private void calculateAabb(Fixture fixture, Transform transform) {
		fixtureAabbLowerLeft.set(Float.MAX_VALUE, Float.MAX_VALUE);
		fixtureAabbUpperRight.set(-Float.MAX_VALUE, -Float.MAX_VALUE);
		Shape.Type shapeType = fixture.getType();
		if (shapeType == Shape.Type.Circle) {
			CircleShape shape = (CircleShape) fixture.getShape();
			float radius = shape.getRadius();
			tmpVertice.set(shape.getPosition());
			tmpVertice.rotate(transform.getRotation()).add(transform.getPosition());
			fixtureAabbLowerLeft.set(tmpVertice.x - radius, tmpVertice.y - radius);
			fixtureAabbUpperRight.set(tmpVertice.x + radius, tmpVertice.y + radius);
		} else if (shapeType == Shape.Type.Polygon) {
			PolygonShape shape = (PolygonShape) fixture.getShape();
			int vertexCount = shape.getVertexCount();

			shape.getVertex(0, tmpVertice);
			fixtureAabbLowerLeft.set(transform.mul(tmpVertice));
			fixtureAabbUpperRight.set(fixtureAabbLowerLeft);
			for (int i = 1; i < vertexCount; i++) {
				shape.getVertex(i, tmpVertice);
				transform.mul(tmpVertice);
				fixtureAabbLowerLeft.x = Math.min(fixtureAabbLowerLeft.x, tmpVertice.x);
				fixtureAabbLowerLeft.y = Math.min(fixtureAabbLowerLeft.y, tmpVertice.y);
				fixtureAabbUpperRight.x = Math.max(fixtureAabbUpperRight.x, tmpVertice.x);
				fixtureAabbUpperRight.y = Math.max(fixtureAabbUpperRight.y, tmpVertice.y);
			}
		}

		bodyAabbLowerLeft.x = Math.min(fixtureAabbLowerLeft.x, bodyAabbLowerLeft.x);
		bodyAabbLowerLeft.y = Math.min(fixtureAabbLowerLeft.y, bodyAabbLowerLeft.y);
		bodyAabbUpperRight.x = Math.max(fixtureAabbUpperRight.x, bodyAabbUpperRight.x);
		bodyAabbUpperRight.y = Math.max(fixtureAabbUpperRight.y, bodyAabbUpperRight.y);
	}
}
