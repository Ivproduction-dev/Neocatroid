package org.catrobat.catroid.test.physics;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.Body;
import com.badlogic.gdx.physics.box2d.CircleShape;
import com.badlogic.gdx.physics.box2d.Shape;
import com.badlogic.gdx.utils.Array;

import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.TouchingSpriteTrigger;
import org.catrobat.catroid.physics.IPhysicsObject;
import org.catrobat.catroid.physics.IPhysicsWorld;
import org.catrobat.catroid.physics.PhysicsBoundaryBox;
import org.catrobat.catroid.physics.PhysicsCollisionListener;
import org.catrobat.catroid.physics.PhysicsLook;
import org.catrobat.catroid.physics.PhysicsObject;
import org.catrobat.catroid.physics.PhysicsWorld;
import org.catrobat.catroid.physics.v2.V2PhysicsWorld;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

public class PhysicsRuntimeTest {
	private static final float EPSILON = 0.0002f;

	@After
	public void clearGrids() {
		TouchingSpriteTrigger.invalidateGrid();
	}

	@Test
	public void transformsFollowWritesAndEveryFixedStepWithoutWrappingAngles() {
		PhysicsWorld world = new PhysicsWorld(1280, 720);
		try {
			world.setGravity(0, 0);
			Sprite sprite = new Sprite("moving");
			PhysicsObject body = world.getPhysicsObject(sprite);
			body.setType(PhysicsObject.Type.DYNAMIC);
			body.setPosition(1, 2);
			body.setDirection(725);
			Vector2 saved = body.getPosition();
			body.setX(3);
			body.setY(4);
			assertEquals(new Vector2(1, 2), saved);
			assertEquals(3, body.getX(), EPSILON);
			assertEquals(4, body.getY(), EPSILON);
			assertEquals(725, body.getDirection(), EPSILON);
			body.setVelocity(60, -120);
			body.setRotationSpeed(60);
			Vector2 velocity = body.getVelocity();
			for (int i = 0; i < 10; i++) {
				world.step(0.017f / 10f);
				assertEquals(i == 9 ? 4f : 3f, body.getX(), EPSILON);
				assertEquals(body.getPosition().x, body.getX(), 0f);
				assertEquals(body.getPosition().y, body.getY(), 0f);
			}
			assertEquals(4, body.getX(), EPSILON);
			assertEquals(2, body.getY(), EPSILON);
			assertEquals(726, body.getDirection(), EPSILON);
			body.activateHangup();
			assertEquals(new Vector2(60, -120), velocity);
			assertEquals(new Vector2(), body.getVelocity());
			body.deactivateHangup(true);
			assertEquals(velocity, body.getVelocity());
			Array<Body> bodies = new Array<>();
			world.getWorld().getBodies(bodies);
			for (Body nativeBody : bodies) {
				if (nativeBody.getUserData() == sprite) {
					assertTrue(nativeBody.isBullet());
					return;
				}
			}
			throw new AssertionError("Missing native body");
		} finally {
			world.dispose();
		}
	}

	@Test
	public void cloneRemovalDestroysBodyAndJointAndDoesNotInvalidateReplacement() {
		PhysicsWorld world = new PhysicsWorld(1280, 720);
		try {
			Sprite original = new Sprite("original");
			PhysicsObject source = world.getPhysicsObject(original);
			CircleShape circle = new CircleShape();
			circle.setRadius(1);
			source.setShape(new Shape[] {circle});
			source.setType(PhysicsObject.Type.DYNAMIC);
			int before = world.getWorld().getBodyCount();
			for (int i = 0; i < 3; i++) {
				Sprite clone = new Sprite("clone");
				clone.isClone = true;
				clone.look = new PhysicsLook(clone, world);
				PhysicsObject copy = world.getPhysicsObject(clone);
				source.copyTo(copy);
				copy.setPosition(50, 0);
				assertTrue(world.createDistanceJoint("joint", original, clone, 50f, null, null));
				assertEquals(before + 1, world.getWorld().getBodyCount());
				clone.look.destroy();
				assertFalse(world.hasPhysicsObject(clone));
				assertTrue(copy.isDisposed());
				assertEquals(before, world.getWorld().getBodyCount());
				assertEquals(0, world.getWorld().getJointCount());
				PhysicsObject replacement = world.getPhysicsObject(clone);
				assertNotSame(copy, replacement);
				copy.dispose();
				assertFalse(replacement.isDisposed());
				replacement.dispose();
				world.removePhysicsObject(clone);
				assertEquals(before, world.getWorld().getBodyCount());
			}
			assertEquals(21f, source.getBoundaryBoxDimensions().x, EPSILON);
		} finally {
			world.dispose();
		}
	}

	@Test
	public void bothWorldsReleaseClonesAndAllowDestroyAfterShutdown() {
		checkShutdown(new PhysicsWorld(1280, 720));
		checkShutdown(new V2PhysicsWorld(0f, -10f));
	}

	private void checkShutdown(IPhysicsWorld world) {
		Sprite clone = new Sprite("clone");
		clone.isClone = true;
		try {
			world.removePhysicsObject(clone);
			assertFalse(world.hasPhysicsObject(clone));
			IPhysicsObject body = world.getPhysicsObject(clone);
			body.dispose();
			assertFalse(world.hasPhysicsObject(clone));
			assertTrue(body.isDisposed());
			clone.look = new PhysicsLook(clone, world);
			IPhysicsObject next = world.getPhysicsObject(clone);
			world.performRayCast("probe", new Vector2(), new Vector2(100, 0));
			world.dispose();
			assertNull(world.getRayCastResult("probe"));
			assertTrue(next.isDisposed());
			assertFalse(world.hasPhysicsObject(clone));
			clone.look.destroy();
			world.step(1f / 60f);
		} finally {
			world.dispose();
		}
	}

	@Test
	public void removingOneCloneOnlyCancelsItsOwnDeferredBounces() {
		IPhysicsWorld world = mock(IPhysicsWorld.class);
		PhysicsCollisionListener listener = new PhysicsCollisionListener(world);
		Sprite removed = new Sprite("removed");
		Sprite live = new Sprite("live");
		PhysicsBoundaryBox.BoundaryBoxIdentifier edge = PhysicsBoundaryBox.BoundaryBoxIdentifier.BBI_HORIZONTAL;
		listener.beginContact(removed, edge);
		listener.beginContact(edge, live);
		listener.forget(removed);
		listener.flushDeferredEvents();
		verify(world, never()).bouncedOnEdge(removed, edge);
		verify(world).bouncedOnEdge(live, edge);
	}
}
