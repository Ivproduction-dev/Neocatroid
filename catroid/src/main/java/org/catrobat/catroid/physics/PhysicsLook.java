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

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.danvexteam.lunoscript_annotations.LunoClass;

import org.catrobat.catroid.common.LookData;
import org.catrobat.catroid.content.Look;
import org.catrobat.catroid.content.Sprite;

@LunoClass
public class PhysicsLook extends Look {

	public static final float SCALE_FACTOR_ACCURACY = 10000.0f;
	private static final int FULL_CIRCLE_DEGREE = 360;
	private static final int HALF_CIRCLE_DEGREE = 180;

	private final IPhysicsObject physicsObject;
	private final IPhysicsWorld owner;
	private final Vector2 velocity = new Vector2();
	private final PhysicsObjectStateHandler physicsObjectStateHandler;

	private boolean isFlippedByAction = false;

	private float followTargetX;
	private float followTargetY;
	private boolean followTargetSet;

	private LookData lastShapeLookData;
	private float lastShapeSize = Float.NaN;
	private long lastShapeFileModified;
	private long lastShapeFileLength;

	public PhysicsLook(Sprite sprite, IPhysicsWorld physicsWorld) {
		super(sprite);
		owner = physicsWorld;
		physicsObject = physicsWorld.getPhysicsObject(sprite);
		physicsObjectStateHandler = new PhysicsObjectStateHandler(this, physicsObject, physicsWorld);
	}

	public boolean isPhysicsObject(IPhysicsObject other) {
		return physicsObject == other;
	}

	public boolean usesWorld(IPhysicsWorld world) {
		return owner == world;
	}

	@Override
	public void destroy() {
		Sprite removed = sprite;
		try {
			super.destroy();
		} finally {
			if (removed != null && removed.isClone && !physicsObject.isDisposed()) {
				owner.removePhysicsObject(removed);
			}
		}
	}

	@Override
	public void copyTo(final Look destination) {
		super.copyTo(destination);
		if (destination instanceof PhysicsLook) {
			this.physicsObject.copyTo(((PhysicsLook) destination).physicsObject);
		}
	}

	@Override
	public void setTransparencyInUserInterfaceDimensionUnit(float percent) {
		super.setTransparencyInUserInterfaceDimensionUnit(percent);
		updatePhysicsObjectState(true);
	}

	private boolean isSamePhysicsShape(LookData lookData) {
		if (lookData == null || lookData != lastShapeLookData) {
			return false;
		}
		if (getSizeInUserInterfaceDimensionUnit() != lastShapeSize) {
			return false;
		}
		java.io.File file = lookData.getFile();
		long modified = file != null ? file.lastModified() : 0L;
		long length = file != null ? file.length() : 0L;
		return modified == lastShapeFileModified && length == lastShapeFileLength;
	}

	private void rememberPhysicsShape(LookData lookData) {
		lastShapeLookData = lookData;
		lastShapeSize = getSizeInUserInterfaceDimensionUnit();
		java.io.File file = lookData != null ? lookData.getFile() : null;
		lastShapeFileModified = file != null ? file.lastModified() : 0L;
		lastShapeFileLength = file != null ? file.length() : 0L;
	}

	@Override
	public void setLookData(LookData lookData) {
		super.setLookData(lookData);
		if (!isSamePhysicsShape(lookData)) {
			owner.changeLook(physicsObject, this);
			rememberPhysicsShape(lookData);
		}
		updatePhysicsObjectState(true);
	}

	@Override
	public void setXInUserInterfaceDimensionUnit(float x) {
		if (isRagdolled()) {
			super.setXInUserInterfaceDimensionUnit(x);
			if (isRagdollFollow()) {
				followTargetX = x;
				followTargetSet = true;
			}
			return;
		}
		setX(applyCenterOffset(x, true, false));
	}

	@Override
	public void setPosition(float x, float y) {
		super.setPosition(x, y);
		if (isRagdolled()) {
			if (isRagdollFollow()) {
				followTargetX = x + getWidth() / 2.0f;
				followTargetY = y + getHeight() / 2.0f;
				followTargetSet = true;
			}
			return;
		}
		if (null != physicsObject) {
			physicsObject.setPosition(applyCenterOffset(x, true, true),
					applyCenterOffset(y, false, true));
		}
	}

	@Override
	public void setX(float x) {
		super.setX(x);
		if (isRagdolled()) {
			if (isRagdollFollow()) {
				followTargetX = x + getWidth() / 2.0f;
				followTargetSet = true;
			}
			return;
		}
		if (null != physicsObject) {
			physicsObject.setX(applyCenterOffset(x, true, true));
		}
	}

	@Override
	public void setY(float y) {
		super.setY(y);
		if (isRagdolled()) {
			if (isRagdollFollow()) {
				followTargetY = y + getHeight() / 2.0f;
				followTargetSet = true;
			}
			return;
		}
		if (null != physicsObject) {
			physicsObject.setY(applyCenterOffset(y, false, true));
		}
	}

	@Override
	public float getAngularVelocityInUserInterfaceDimensionUnit() {
		return physicsObject.getRotationSpeed();
	}

	@Override
	public float getXVelocityInUserInterfaceDimensionUnit() {
		if (sprite.isGliding()) {
			return sprite.getGlidingVelocityX();
		}
		physicsObject.readVelocity(velocity);
		return velocity.x;
	}

	@Override
	public float getYVelocityInUserInterfaceDimensionUnit() {
		if (sprite.isGliding()) {
			return sprite.getGlidingVelocityY();
		}
		physicsObject.readVelocity(velocity);
		return velocity.y;
	}

	@Override
	public float getMotionDirectionInUserInterfaceDimensionUnit() {
		if (physicsObject == null) {
			return super.getMotionDirectionInUserInterfaceDimensionUnit();
		}
		physicsObject.readVelocity(velocity);
		if (velocity.x == 0f && velocity.y == 0f) {
			return super.getMotionDirectionInUserInterfaceDimensionUnit();
		}
		float motionDirection = DEGREE_UI_OFFSET - (float) Math.toDegrees(
				Math.atan2(velocity.y, velocity.x));
		return breakDownCatroidAngle(motionDirection);
	}

	@Override
	public float getLookDirectionInUserInterfaceDimensionUnit() {
		float direction = 0f;
		switch (getRotationMode()) {
			case ROTATION_STYLE_NONE:
				direction = DEGREE_UI_OFFSET;
				break;
			case ROTATION_STYLE_ALL_AROUND:
				direction = convertStageAngleToCatroidAngle(getRotation());
				break;
			case ROTATION_STYLE_LEFT_RIGHT_ONLY:
				direction = isFlipped() ? -DEGREE_UI_OFFSET : DEGREE_UI_OFFSET;
				break;
		}
		return direction;
	}

	@Override
	public float getX() {
		float x = applyCenterOffset(physicsObject.getX(), true, false);
		super.setX(x);
		return x;
	}

	@Override
	public float getY() {
		float y = applyCenterOffset(physicsObject.getY(), false, false);
		super.setY(y);
		return y;
	}

	@Override
	public float getRotation() {
		if(physicsObject == null) {
			return super.getRotation();
		}
		float realRotation = physicsObject.getDirection() % FULL_CIRCLE_DEGREE;
		super.setRotation(realRotation);
		float rotation = super.getRotation();
		if (realRotation < 0) {
			realRotation += FULL_CIRCLE_DEGREE;
		}
		switch (super.getRotationMode()) {
			case ROTATION_STYLE_NONE:
				super.setRotation(0f);
				break;
			case ROTATION_STYLE_ALL_AROUND:
				super.setRotation(rotation);
				break;
			case ROTATION_STYLE_LEFT_RIGHT_ONLY:
				super.setRotation(0f);
				flipLookDataIfNeeded(realRotation);
				break;
		}
		return super.getRotation();
	}

	@Override
	public void setRotation(float degrees) {
		super.setRotation(degrees);
		if (isRagdolled()) {
			return;
		}
		if (null != physicsObject) {
			physicsObject.setDirection(super.getRotation() % FULL_CIRCLE_DEGREE);
		}
	}

	@Override
	public void setRotationMode(int mode) {
		super.setRotationMode(mode);
		if (physicsObject != null && !isRagdolled()) {
			float physicalDirection = (-getMotionDirectionInUserInterfaceDimensionUnit()
					+ DEGREE_UI_OFFSET) % FULL_CIRCLE_DEGREE;
			physicsObject.setDirection(physicalDirection);
			physicsObject.setFixedRotation(mode != ROTATION_STYLE_ALL_AROUND);
		}
		updatePhysicsObjectState(true);
	}

	@Override
	public void setMotionDirectionInUserInterfaceDimensionUnit(float degrees) {
		super.setMotionDirectionInUserInterfaceDimensionUnit(degrees);
		if (physicsObject != null && !isRagdolled()) {
			float physicalDirection = (-degrees + DEGREE_UI_OFFSET) % FULL_CIRCLE_DEGREE;
			physicsObject.setDirection(physicalDirection);
		}
	}

	@Override
	public void setScale(float scaleX, float scaleY) {
		int scaleXComp = Math.round(scaleX * SCALE_FACTOR_ACCURACY);
		int scaleYComp = Math.round(scaleY * SCALE_FACTOR_ACCURACY);

		int oldScaleXComp = Math.round(getScaleX() * SCALE_FACTOR_ACCURACY);
		int oldScaleYComp = Math.round(getScaleY() * SCALE_FACTOR_ACCURACY);
		if (scaleXComp == oldScaleXComp && scaleYComp == oldScaleYComp) {
			return;
		}

		super.setScale(scaleX, scaleY);

		if (isRagdolled()) {
			return;
		}
		if (physicsObject != null) {
			owner.changeLook(physicsObject, this);
			rememberPhysicsShape(getLookData());
			updatePhysicsObjectState(true);
		}
	}

	@Override
	public void setLookVisible(boolean visible) {
		super.setLookVisible(visible);
		updatePhysicsObjectState(true);
	}

	@Override
	public void draw(Batch batch, float parentAlpha) {
		if (physicsObject.isDisposed()) {
			return;
		}
		if (isRagdollFollow()) {
			updateRagdollFollow();
			getX();
			getY();
			getRotation();
		} else if (followTargetSet) {
			followTargetSet = false;
		}
		physicsObjectStateHandler.checkHangup(true);
		super.draw(batch, parentAlpha);
	}

	public void updatePhysicsObjectState(boolean record) {
		if (physicsObject != null && !physicsObject.isDisposed()) {
			physicsObjectStateHandler.update(record);
		}
	}

	public boolean isHangedUp() {
		return physicsObjectStateHandler.isHangedUp();
	}

	public void setNonColliding(boolean nonColliding) {
		physicsObjectStateHandler.setNonColliding(nonColliding);
	}

	public void startGlide() {
		physicsObjectStateHandler.activateGlideTo();
	}

	public void stopGlide() {
		physicsObjectStateHandler.deactivateGlideTo();
	}

	public void updateFlippedByAction() {
		isFlippedByAction = !isFlippedByAction;
	}

	public void setFlippedByDegree(float degree) {
		float direction = getMotionDirectionInUserInterfaceDimensionUnit();
		float newDirection = (degree + direction) % FULL_CIRCLE_DEGREE;
		setFlippedByDirection(newDirection);
	}

	public void setFlippedByDirection(float newDirection) {
		newDirection %= FULL_CIRCLE_DEGREE;
		if (newDirection < 0) {
			newDirection += FULL_CIRCLE_DEGREE;
		}
		float direction = getMotionDirectionInUserInterfaceDimensionUnit() - Look.DEGREE_UI_OFFSET;
		if ((direction >= 0 && direction <= HALF_CIRCLE_DEGREE) != (newDirection >= 0 && newDirection <= HALF_CIRCLE_DEGREE)) {
			updateFlippedByAction();
		}
	}

	private boolean isRagdolled() {
		return sprite != null && sprite.ragdollMode > 0;
	}

	private boolean isRagdollFollow() {
		return sprite != null && sprite.ragdollMode == 2;
	}

	private void updateRagdollFollow() {
		if (physicsObject == null) {
			return;
		}
		float centerX = physicsObject.getX() + getWidth() / 2.0f;
		float centerY = physicsObject.getY() + getHeight() / 2.0f;
		if (!followTargetSet) {
			followTargetX = centerX;
			followTargetY = centerY;
			followTargetSet = true;
		}
		float dx = followTargetX - centerX;
		float dy = followTargetY - centerY;
		physicsObject.readVelocity(velocity);
		float stiffness = 6.0f;
		float blend = 0.2f;
		physicsObject.setVelocity(
				velocity.x + (dx * stiffness - velocity.x) * blend,
				velocity.y + (dy * stiffness - velocity.y) * blend);
	}

	private void flipLookDataIfNeeded(float realRotation) {
		boolean orientedRight = realRotation > HALF_CIRCLE_DEGREE || realRotation == 0;
		boolean orientedLeft = realRotation <= HALF_CIRCLE_DEGREE && realRotation != 0;
		boolean isLookDataFlipped = isFlipped();
		if (isFlippedByAction) {
			isLookDataFlipped = !isLookDataFlipped;
		}
		if (lookData != null && ((isLookDataFlipped && orientedRight) || (!isLookDataFlipped && orientedLeft))) {
			lookData.getTextureRegion().flip(true, false);
		}
	}

	private float applyCenterOffset(float coordinate, boolean isXCoordinate, boolean add) {
		float screenParam = isXCoordinate ? getWidth() : getHeight();
		if (add) {
			return coordinate + screenParam / 2.0f;
		} else {
			return coordinate - screenParam / 2.0f;
		}
	}
}
