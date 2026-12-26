package org.catrobat.catroid.sensing;

import com.badlogic.gdx.math.Polygon;
import com.badlogic.gdx.math.Rectangle;

import org.catrobat.catroid.content.Look;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.TouchingSpriteTrigger;
import org.catrobat.catroid.physics.PhysicsLook;
import org.catrobat.catroid.physics.PhysicsObject;
import org.catrobat.catroid.physics.PhysicsWorld;
import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class CollisionGridTest {
	private static final class Square extends Look {
		private final Polygon[] shape = {new Polygon(new float[] {0, 0, 10, 0, 10, 10, 0, 10})};

		Square(Sprite sprite, float x) {
			super(sprite);
			setBounds(x, 0, 10, 10);
		}

		@Override
		public Rectangle getOpaqueHitbox() {
			return getHitbox();
		}

		@Override
		public Polygon[] getCurrentCollisionPolygon() {
			shape[0].setPosition(getX(), getY());
			return shape;
		}
	}

	private Sprite square(String name, float x) {
		Sprite sprite = new Sprite(name);
		sprite.look = new Square(sprite, x);
		return sprite;
	}

	@After
	public void clearGrids() {
		TouchingSpriteTrigger.invalidateGrid();
	}

	@Test
	public void firstTouchUsesStageOrderAfterMovesAndCloneChanges() {
		Sprite self = square("self", 10);
		Sprite first = square("first", -5000);
		Sprite second = square("second", 12);
		List<Sprite> sprites = new ArrayList<>();
		Collections.addAll(sprites, self, first, second);
		while (sprites.size() <= CollisionGrid.MIN_SPRITES) {
			sprites.add(square("distant" + sprites.size(), 1000 * sprites.size()));
		}
		assertSame(second, CollisionDetection.findTouchingSprite(self.look, self, sprites, 1));
		first.look.setX(11);
		assertSame(first, CollisionDetection.findTouchingSprite(self.look, self, sprites, 1));
		first.look.setX(40);
		assertSame(second, CollisionDetection.findTouchingSprite(self.look, self, sprites, 1));
		second.look.setLookVisible(false);
		assertNull(CollisionDetection.findTouchingSprite(self.look, self, sprites, 1));
		assertFalse(CollisionDetection.checkCollisionWithAny(self.look, sprites, true));
		second.look.setLookVisible(true);
		assertTrue(CollisionDetection.checkCollisionWithAny(self.look, sprites, true));
		sprites.remove(second);
		assertNull(CollisionDetection.findTouchingSprite(self.look, self, sprites, 2));
		Sprite clone = square("clone", 11);
		clone.isClone = true;
		sprites.add(clone);
		assertSame(clone, CollisionDetection.findTouchingSprite(self.look, self, sprites, 3));
		first.look = new Square(first, 13);
		assertSame(first, CollisionDetection.findTouchingSprite(self.look, self, sprites, 3));
		Collections.swap(sprites, 1, sprites.size() - 1);
		assertSame(clone, CollisionDetection.findTouchingSprite(self.look, self, sprites, 4));
	}

	@Test
	public void triggerAndPolygonGridsReceiveIndependentMovementUpdates() {
		CollisionGrid touch = new CollisionGrid(CollisionGrid.Bounds.TOUCH);
		CollisionGrid polygons = new CollisionGrid(CollisionGrid.Bounds.HITBOX);
		Sprite sprite = square("moving", -2000);
		List<Sprite> sprites = Collections.singletonList(sprite);
		sprite.look.setLookVisible(false);
		for (int i = 0; i < 10; i++) {
			float x = (i % 2 == 0) ? -2000 : 2000;
			sprite.look.setX(x);
			assertIndexed(touch, sprites, x);
			assertIndexed(polygons, sprites, x);
		}
	}

	@Test
	public void simulatedMovementUpdatesGridBeforeDraw() {
		PhysicsWorld world = new PhysicsWorld(1280, 720);
		try {
			Sprite sprite = new Sprite("body");
			sprite.look = new PhysicsLook(sprite, world);
			sprite.look.setSize(10, 10);
			sprite.look.setPosition(-70, 0);
			PhysicsObject object = world.getPhysicsObject(sprite);
			object.setType(PhysicsObject.Type.DYNAMIC);
			object.setVelocity(1200, 0);
			world.setGravity(0, 0);
			CollisionGrid grid = new CollisionGrid(CollisionGrid.Bounds.TOUCH);
			List<Sprite> sprites = Collections.singletonList(sprite);
			grid.prepare(sprites, 1);
			grid.prepare(sprites, 1);
			object.setX(505);
			grid.prepare(sprites, 1);
			assertTrue(grid.beginQuery(500, 0, 510, 10));
			assertEquals(0, grid.next());
			object.setX(-65);
			grid.prepare(sprites, 1);
			grid.prepare(sprites, 1);
			for (int i = 0; i < 5; i++) {
				world.step(1f / 60f);
			}
			grid.prepare(sprites, 1);
			assertTrue(grid.beginQuery(30, 0, 40, 10));
			assertEquals(0, grid.next());
			assertTrue(grid.beginQuery(-70, 0, -69, 10));
			assertEquals(-1, grid.next());
		} finally {
			world.dispose();
		}
	}

	private void assertIndexed(CollisionGrid grid, List<Sprite> sprites, float x) {
		grid.prepare(sprites, 1);
		assertTrue(grid.beginQuery(x, 0, x + 10, 10));
		assertEquals(0, grid.next());
		assertEquals(-1, grid.next());
		assertTrue(grid.beginQuery(-x, 0, -x + 10, 10));
		assertEquals(-1, grid.next());
	}
}
