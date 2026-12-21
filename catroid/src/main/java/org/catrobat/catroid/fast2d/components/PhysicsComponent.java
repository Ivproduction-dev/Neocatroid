package org.catrobat.catroid.fast2d.components;

import com.artemis.PooledComponent;
import com.badlogic.gdx.physics.box2d.Body;

public class PhysicsComponent extends PooledComponent {
    public Body body = null;

    public boolean isDynamic = true;
    public String shapeType = "BOX";
    public float density = 1f;
    public float friction = 0.5f;
    public float bounce = 0f;
    public boolean isSensor = false;
    public short groupIndex = 0;

    public boolean fixtureValid = false;
    public Body fixtureBody = null;
    public float fixtureHalfWidth = 0f;
    public float fixtureHalfHeight = 0f;
    public String fixtureShapeType = null;
    public float fixtureDensity = 0f;
    public float fixtureFriction = 0f;
    public float fixtureBounce = 0f;
    public boolean fixtureIsSensor = false;
    public short fixtureGroupIndex = 0;
    public boolean fixtureIsDynamic = false;

    @Override
    protected void reset() {
        body = null;
        isDynamic = true;
        shapeType = "BOX";
        density = 1f;
        friction = 0.5f;
        bounce = 0f;
        isSensor = false;
        groupIndex = 0;
        fixtureValid = false;
        fixtureBody = null;
        fixtureHalfWidth = 0f;
        fixtureHalfHeight = 0f;
        fixtureShapeType = null;
        fixtureDensity = 0f;
        fixtureFriction = 0f;
        fixtureBounce = 0f;
        fixtureIsSensor = false;
        fixtureGroupIndex = 0;
        fixtureIsDynamic = false;
    }
}