package org.catrobat.catroid.test.physics;

import org.catrobat.catroid.content.EventWrapper;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.physics.IPhysicsObject;
import org.catrobat.catroid.physics.PhysicsObject.Type;
import org.catrobat.catroid.physics.v2.V2PhysicsObject.ShapeDesc;
import org.catrobat.catroid.physics.v2.V2PhysicsWorld;
import org.junit.Test;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;

public class V2PhysicsSensorTest {
    @Test
    public void sensorReportsSeparationWithOneStepPerFrame() {
        checkSensor(1f / 60f);
    }

    @Test
    public void sensorReportsSeparationWithTwoStepsPerFrame() {
        checkSensor(1f / 30f);
    }

    private void checkSensor(float delta) {
        V2PhysicsWorld world = new V2PhysicsWorld(0, 0);
        try {
            Sprite visitor = new Sprite("visitor");
            AtomicInteger events = new AtomicInteger();
            visitor.look.addListener(event -> {
                if (event instanceof EventWrapper) {
                    events.incrementAndGet();
                }
                return false;
            });
            ShapeDesc circle = new ShapeDesc(ShapeDesc.CIRCLE, new float[]{0, 0, 1});
            IPhysicsObject sensor = world.getPhysicsObject(new Sprite("sensor"));
            sensor.setType(Type.FIXED);
            sensor.setShape(Collections.singletonList(circle));
            sensor.setSensor(true);
            IPhysicsObject body = world.getPhysicsObject(visitor);
            body.setType(Type.DYNAMIC);
            body.setShape(Collections.singletonList(circle));

            world.step(delta);
            assertEquals(0, events.get());
            body.setPosition(100, 0);
            world.step(delta);
            world.step(delta);
            assertEquals("One specific and one wildcard event", 2, events.get());
        } finally {
            world.dispose();
        }
    }
}
