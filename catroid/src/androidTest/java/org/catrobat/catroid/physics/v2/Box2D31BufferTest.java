package org.catrobat.catroid.physics.v2;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.badlogic.gdx.math.Vector2;

import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.physics.IPhysicsObject;
import org.catrobat.catroid.physics.PhysicsObject;
import org.catrobat.catroid.physics.PhysicsWorld;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class Box2D31BufferTest {
    private final V2PhysicsWorld world = new V2PhysicsWorld(0f, 0f);

    @After
    public void dispose() {
        world.dispose();
    }

    private IPhysicsObject circle(Sprite sprite, float x) {
        assertTrue(world.getWorldHandle() != 0);
        IPhysicsObject body = world.getPhysicsObject(sprite);
        body.setType(PhysicsObject.Type.DYNAMIC);
        body.setShape(Collections.singletonList(new V2PhysicsObject.ShapeDesc(
                V2PhysicsObject.ShapeDesc.CIRCLE, new float[] {0f, 0f, 1f})));
        body.setPosition(x, 0f);
        return body;
    }

    @Test
    public void writesAndStepInvalidateSnapshotAndRayMissIgnoresPreviousHit() {
        Sprite sprite = new Sprite("target");
        IPhysicsObject body = circle(sprite, 50f);
        Vector2 before = body.getPosition();
        body.setX(65f);
        body.setY(10f);
        body.setDirection(90f);
        assertEquals(65f, body.getX(), 0.001f);
        assertEquals(10f, body.getY(), 0.001f);
        assertEquals(90f, body.getDirection(), 0.05f);
        assertEquals(new Vector2(50f, 0f), before);
        body.setVelocity(60f, 0f);
        world.step(1f / 60f);
        assertEquals(66f, body.getX(), 0.001f);
        world.performRayCast("ray", new Vector2(0, 10), new Vector2(100, 10));
        PhysicsWorld.RayCastResult first = world.getRayCastResult("ray");
        assertTrue(first.hasHit);
        assertSame(sprite, first.hitSprite);
        assertEquals(56f, first.hitPoint.x, 0.001f);
        float[] point = new float[2];
        assertEquals(1f, world.castLightRay(0, 10, 100, 10,
                Collections.singleton("target"), point), 0f);
        assertEquals(100f, point[0], 0f);
        world.removePhysicsObject(sprite);
        world.performRayCast("ray", new Vector2(0, 10), new Vector2(100, 10));
        assertFalse(world.getRayCastResult("ray").hasHit);
        assertTrue(first.hasHit);
    }

    @Test
    public void contactBufferReturnsOnlyTheWrittenPrefix() {
        IPhysicsObject a = circle(new Sprite("a"), 0f);
        IPhysicsObject b = circle(new Sprite("b"), 15f);
        a.setBounceFactor(0);
        b.setBounceFactor(0);
        world.step(1f / 60f);
        long[] pairs = new long[2 + 2 * Box2D31Bridge.MAX_CONTACT_PAIRS];
        assertEquals(4, Box2D31Bridge.nPollContactEventsInto(world.getWorldHandle(), pairs));
        assertEquals(1L, pairs[0]);
        assertEquals(0L, pairs[1]);
        b.setX(100f);
        world.step(1f / 60f);
        assertEquals(4, Box2D31Bridge.nPollContactEventsInto(world.getWorldHandle(), pairs));
        assertEquals(0L, pairs[0]);
        assertEquals(1L, pairs[1]);
        world.step(1f / 60f);
        assertEquals(0, Box2D31Bridge.nPollContactEventsInto(world.getWorldHandle(), pairs));
    }
}
