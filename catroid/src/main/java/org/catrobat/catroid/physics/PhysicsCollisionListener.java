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

import com.badlogic.gdx.physics.box2d.Contact;
import com.badlogic.gdx.physics.box2d.ContactImpulse;
import com.badlogic.gdx.physics.box2d.ContactListener;
import com.badlogic.gdx.physics.box2d.Fixture;
import com.badlogic.gdx.physics.box2d.Manifold;
import com.danvexteam.lunoscript_annotations.LunoClass;

import org.catrobat.catroid.content.Sprite;

import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

@LunoClass
public class PhysicsCollisionListener implements ContactListener {

	public static final String COLLISION_MESSAGE_ESCAPE_CHAR = "\t";
	public static final String COLLISION_MESSAGE_CONNECTOR = "<" + COLLISION_MESSAGE_ESCAPE_CHAR
			+ "-" + COLLISION_MESSAGE_ESCAPE_CHAR + ">";

	private final IPhysicsWorld physicsWorld;

	public PhysicsCollisionListener(IPhysicsWorld physicsWorld) {
		this.physicsWorld = physicsWorld;
	}

	private final Map<CollidingSprites, PhysicalCollision> collidingSpritesToCollisionMap = new HashMap<>();

	private static final class DeferredContact {
		final Sprite sprite;
		final Object other;

		DeferredContact(Sprite sprite, Object other) {
			this.sprite = sprite;
			this.other = other;
		}
	}

	private final Queue<DeferredContact> deferredEvents = new ConcurrentLinkedQueue<>();

	public void forget(Sprite sprite) {
		collidingSpritesToCollisionMap.keySet().removeIf(pair -> pair.sprite1 == sprite || pair.sprite2 == sprite);
		deferredEvents.removeIf(event -> event.sprite == sprite || event.other == sprite);
	}

	public void clear() {
		collidingSpritesToCollisionMap.clear();
		deferredEvents.clear();
	}

	private void registerContact(Sprite sprite1, Sprite sprite2) {
		CollidingSprites collidingSprites = new CollidingSprites(sprite1, sprite2);
		collidingSpritesToCollisionMap.computeIfAbsent(collidingSprites, PhysicalCollision::new)
				.increaseContactCounter();
	}

	private void unregisterContact(Sprite sprite1, Sprite sprite2) {
		CollidingSprites collidingSprites = new CollidingSprites(sprite1, sprite2);
		PhysicalCollision physicalCollision = collidingSpritesToCollisionMap.get(collidingSprites);
		if (physicalCollision != null) {
			physicalCollision.decreaseContactCounter();

			if (physicalCollision.getContactCounter() == 0) {
				physicalCollision.sendBounceOffEvents();
				collidingSpritesToCollisionMap.remove(collidingSprites);
			}
		}
	}

	@Override
	public void beginContact(Contact contact) {
		beginContact(userDataOf(contact.getFixtureA()), userDataOf(contact.getFixtureB()));
	}

	public void beginContact(Object a, Object b) {
		if (a instanceof Sprite && b instanceof PhysicsBoundaryBox.BoundaryBoxIdentifier) {
			deferredEvents.add(new DeferredContact((Sprite) a, b));
		} else if (a instanceof PhysicsBoundaryBox.BoundaryBoxIdentifier && (b instanceof Sprite)) {
			deferredEvents.add(new DeferredContact((Sprite) b, a));
		} else if (a instanceof Sprite && b instanceof Sprite) {
			Sprite sprite1 = (Sprite) a;
			Sprite sprite2 = (Sprite) b;
			registerContact(sprite1, sprite2);
		}
	}

	@Override
	public void endContact(Contact contact) {
		endContact(userDataOf(contact.getFixtureA()), userDataOf(contact.getFixtureB()));
	}

	public void endContact(Object a, Object b) {
		if (a instanceof Sprite && b instanceof Sprite) {
			deferredEvents.add(new DeferredContact((Sprite) a, b));
		}
	}

	private Object userDataOf(Fixture fixture) {
		Object bodyUserData = fixture.getBody().getUserData();
		return bodyUserData != null ? bodyUserData : fixture.getUserData();
	}

	@Override
	public void preSolve(Contact contact, Manifold oldManifold) {
	}

	@Override
	public void postSolve(Contact contact, ContactImpulse impulse) {
	}

	public void flushDeferredEvents() {
		DeferredContact event;
		while ((event = deferredEvents.poll()) != null) {
			if (event.other instanceof Sprite) {
				unregisterContact(event.sprite, (Sprite) event.other);
			} else {
				physicsWorld.bouncedOnEdge(event.sprite, (PhysicsBoundaryBox.BoundaryBoxIdentifier) event.other);
			}
		}
	}
}
