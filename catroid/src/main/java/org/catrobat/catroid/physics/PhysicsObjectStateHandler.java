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
import com.danvexteam.lunoscript_annotations.LunoClass;

@LunoClass
public class PhysicsObjectStateHandler {

	private final PhysicsLook physicsLook;
	private final IPhysicsObject physicsObject;
	private final IPhysicsWorld physicsWorld;
	private final Vector2 center = new Vector2();

	private boolean glideToIsActive = false;
	private boolean hangedUp = false;
	private boolean fixed = false;
	private boolean nonColliding = false;

	PhysicsObjectStateHandler(PhysicsLook physicsLook, IPhysicsObject physicsObject, IPhysicsWorld physicsWorld) {
		this.physicsLook = physicsLook;
		this.physicsObject = physicsObject;
		this.physicsWorld = physicsWorld;
	}

	private boolean isOutsideActiveArea() {
		physicsObject.readMassCenter(center);
		PhysicsWorldConverter.convertBox2dToNormalVector(center, center);
		Vector2 area = physicsWorld.getActiveArea();
		float radius = physicsObject.getCircumference();
		return Math.abs(center.x - physicsWorld.getActiveAreaCenterX()) - radius > area.x / 2f
				|| Math.abs(center.y - physicsWorld.getActiveAreaCenterY()) - radius > area.y / 2f;
	}

	private boolean shouldDisableCollisions() {
		return physicsLook.getAlpha() == 0f || isOutsideActiveArea() || !physicsLook.isLookVisible();
	}

	boolean checkHangup(boolean record) {
		return checkHangup(record, shouldDisableCollisions());
	}

	private boolean checkHangup(boolean record, boolean disableCollisions) {
		boolean shouldBeHangedUp = disableCollisions || glideToIsActive;
		boolean deactivateHangup = hangedUp && !shouldBeHangedUp;
		boolean activateHangup = !hangedUp && shouldBeHangedUp;
		if (deactivateHangup) {
			physicsObject.deactivateHangup(record);
		} else if (activateHangup) {
			physicsObject.activateHangup();
		}
		hangedUp = shouldBeHangedUp;
		return hangedUp;
	}

	private boolean checkNonColliding(boolean record, boolean shouldBeNonColliding) {
		boolean deactivateNonColliding = nonColliding && !shouldBeNonColliding;
		boolean activateNonColliding = !nonColliding && shouldBeNonColliding;
		if (deactivateNonColliding) {
			physicsObject.deactivateNonColliding(record, false);
		} else if (activateNonColliding) {
			physicsObject.activateNonColliding(false);
		}
		nonColliding = shouldBeNonColliding;
		return nonColliding;
	}

	private boolean checkFixed(boolean record) {
		boolean shouldBeFixed = glideToIsActive;
		boolean deactivateFix = fixed && !shouldBeFixed;
		boolean activateFix = !fixed && shouldBeFixed;
		if (deactivateFix) {
			physicsObject.deactivateFixed(record);
		} else if (activateFix) {
			physicsObject.activateFixed();
		}
		fixed = shouldBeFixed;
		return fixed;
	}

	public void update(boolean record) {
		boolean disableCollisions = shouldDisableCollisions();
		checkHangup(record, disableCollisions);
		checkNonColliding(record, disableCollisions);
		checkFixed(record);
		updateRotation();
	}

	public void updateRotation() {
		boolean rotationCondition =
				!(physicsLook.getRotationMode() == PhysicsLook.ROTATION_STYLE_ALL_AROUND);
		physicsObject.setFixedRotation(rotationCondition);
	}

	public void activateGlideTo() {
		if (!glideToIsActive) {
			glideToIsActive = true;
			physicsLook.updatePhysicsObjectState(true);
		}
	}

	public void deactivateGlideTo() {
		glideToIsActive = false;
		physicsLook.updatePhysicsObjectState(true);
	}

	public boolean isHangedUp() {
		return hangedUp;
	}

	public void setNonColliding(boolean nonColliding) {
		if (this.nonColliding != nonColliding) {
			this.nonColliding = nonColliding;
			update(true);
		}
	}
}
