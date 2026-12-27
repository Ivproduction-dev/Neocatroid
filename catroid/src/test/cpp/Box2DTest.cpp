#include <box2d/box2d.h>
#include <cassert>
#include <cmath>

#define BRIDGE(method) Java_org_catrobat_catroid_physics_v2_Box2D31Bridge_##method

namespace {

struct World {
    jlong handle;
    b2WorldId id;

    explicit World(float gravity = 0.0f)
        : handle(BRIDGE(nCreateWorld)(nullptr, nullptr, 0, gravity)), id(b2LoadWorldId(handle)) {
        assert(b2World_IsValid(id));
        assert(b2World_IsContinuousEnabled(id));
        assert(b2World_GetWorkerCount(id) == 1);
    }

    ~World() { BRIDGE(nDestroyWorld)(nullptr, nullptr, handle); }

    jlong body(int type, float x, float y, float angle, bool locked = false) const {
        jlong h = BRIDGE(nCreateBody)(nullptr, nullptr, handle, type, x, y, angle, locked, false, 1, 0, 0);
        assert(b2Body_IsValid(b2LoadBodyId(h)));
        return h;
    }

    void step(int count = 1) const {
        for (int i = 0; i < count; ++i) {
            BRIDGE(nStep)(nullptr, nullptr, handle, 1.0f / 60.0f, 4);
        }
    }
};

void circle(jlong body, float radius) {
    BRIDGE(nAddCircle)(nullptr, nullptr, body, 1, 0.6f, 0, 1, -1, false, 0, 0, radius);
}

void checkFrames(b2JointId joint, b2Vec2 pivot, b2Vec2 axis) {
    assert(b2Joint_IsValid(joint));
    assert(!b2Joint_GetCollideConnected(joint));
    b2WorldTransform a = b2MulWorldTransforms(b2Body_GetTransform(b2Joint_GetBodyA(joint)),
            b2Joint_GetLocalFrameA(joint));
    b2WorldTransform b = b2MulWorldTransforms(b2Body_GetTransform(b2Joint_GetBodyB(joint)),
            b2Joint_GetLocalFrameB(joint));
    assert(b2Distance(a.p, pivot) < 0.0001f);
    assert(b2Distance(b.p, pivot) < 0.0001f);
    assert(b2Distance(b2Rot_GetXAxis(a.q), axis) < 0.0001f);
    assert(b2Distance(b2Rot_GetXAxis(b.q), axis) < 0.0001f);
}

void joints() {
    World world;
    jlong a = world.body(0, -2, 3, 2.9f);
    jlong b = world.body(2, 4, -1, -2.7f);
    circle(b, 0.4f);
    b2BodyId body = b2LoadBodyId(b);
    b2Vec2 pivot = {1.5f, 2};
    b2WorldTransform start = b2Body_GetTransform(body);

    jlong h = BRIDGE(nCreateDistanceJoint)(nullptr, nullptr, world.handle, a, b,
            1, 2, -3, 0.5f, 6, 4, 0.75f, true);
    b2JointId joint = b2LoadJointId(h);
    assert(b2Joint_IsValid(joint));
    assert(b2Joint_GetCollideConnected(joint));
    assert(b2Distance(b2Joint_GetLocalFrameA(joint).p, {1, 2}) == 0);
    assert(b2Distance(b2Joint_GetLocalFrameB(joint).p, {-3, 0.5f}) == 0);
    assert(b2DistanceJoint_GetRestLength(joint) == 6);
    assert(b2DistanceJoint_IsSpringEnabled(joint));
    assert(b2DistanceJoint_GetSpringHertz(joint) == 4);
    assert(b2DistanceJoint_GetSpringDampingRatio(joint) == 0.75f);
    BRIDGE(nDestroyJoint)(nullptr, nullptr, h);

    h = BRIDGE(nCreateRevoluteJoint)(nullptr, nullptr, world.handle, a, b, pivot.x, pivot.y, false);
    joint = b2LoadJointId(h);
    checkFrames(joint, pivot, {1, 0});
    assert(std::abs(b2RevoluteJoint_GetCurrentAngle(joint)) < 0.0001f);
    BRIDGE(nDestroyJoint)(nullptr, nullptr, h);

    h = BRIDGE(nCreateWeldJoint)(nullptr, nullptr, world.handle, a, b, pivot.x, pivot.y, false);
    checkFrames(b2LoadJointId(h), pivot, {1, 0});
    world.step(10);
    assert(b2Distance(b2Body_GetPosition(body), start.p) < 0.001f);
    assert(std::abs(b2RelativeAngle(start.q, b2Body_GetRotation(body))) < 0.001f);
    BRIDGE(nDestroyJoint)(nullptr, nullptr, h);

    h = BRIDGE(nCreatePrismaticJoint)(nullptr, nullptr, world.handle, a, b, pivot.x, pivot.y, 0, 0, false);
    checkFrames(b2LoadJointId(h), pivot, b2Rot_GetXAxis(b2Body_GetRotation(b2LoadBodyId(a))));
    BRIDGE(nDestroyJoint)(nullptr, nullptr, h);

    h = BRIDGE(nCreatePrismaticJoint)(nullptr, nullptr, world.handle, a, b, pivot.x, pivot.y, -3, 4, false);
    joint = b2LoadJointId(h);
    checkFrames(joint, pivot, {-0.6f, 0.8f});
    BRIDGE(nSetLinearVelocity)(nullptr, nullptr, b, -3, 4);
    world.step(12);
    assert(std::abs(b2PrismaticJoint_GetCurrentTranslation(joint) - 1) < 0.001f);
    assert(b2Distance(b2Body_GetPosition(body), {3.4f, -0.2f}) < 0.001f);
    assert(std::abs(b2RelativeAngle(start.q, b2Body_GetRotation(body))) < 0.001f);
}

void rotationLocks() {
    World world;
    jlong b = world.body(2, 0, 0, 0, true);
    b2BodyId id = b2LoadBodyId(b);
    assert(b2Body_GetMotionLocks(id).angularZ);
    b2Body_SetMotionLocks(id, {true, false, true});
    BRIDGE(nSetFixedRotation)(nullptr, nullptr, b, false);
    b2MotionLocks locks = b2Body_GetMotionLocks(id);
    assert(locks.linearX && !locks.linearY && !locks.angularZ);
}

void materials() {
    World world(-10);
    jlong ground = world.body(0, 0, 0, 0);
    jlong crate = world.body(2, 0, 1, 0);
    b2Body_EnableSleeping(b2LoadBodyId(crate), false);
    b2ShapeDef def = b2DefaultShapeDef();
    b2Polygon floor = b2MakeBox(10, 0.5f);
    b2Polygon box = b2MakeBox(0.5f, 0.5f);
    b2CreatePolygonShape(b2LoadBodyId(ground), &def, &floor);
    b2ShapeId shape = b2CreatePolygonShape(b2LoadBodyId(crate), &def, &box);
    world.step(60);
    assert(b2World_GetCounters(world.id).recycledContactCount == 1);
    BRIDGE(nSetShapesSurface)(nullptr, nullptr, ground, 0.1f, -1);
    world.step();
    assert(b2World_GetCounters(world.id).recycledContactCount == 0);
    world.step();
    assert(b2World_GetCounters(world.id).recycledContactCount == 1);
    BRIDGE(nSetShapesSurface)(nullptr, nullptr, crate, -1, 0.9f);
    world.step();
    assert(b2World_GetCounters(world.id).recycledContactCount == 0);
    int calls = 0;
    b2World_SetPreSolveCallback(world.id, [](b2ShapeId, b2ShapeId, b2Manifold*, void* context) {
        ++*static_cast<int*>(context);
    }, nullptr, &calls);
    b2Shape_EnablePreSolveEvents(shape, true);
    world.step(5);
    assert(calls == 5);
    b2Shape_EnablePreSolveEvents(shape, false);
    world.step(5);
    assert(calls == 5);
}

void continuousCollision() {
    World world;
    jlong wall = world.body(0, 0, 0, 0);
    BRIDGE(nAddSegment)(nullptr, nullptr, wall, 1, 0, 0, 1, -1, false, 0, -5, 0, 5);
    jlong bullet = world.body(2, -2, 0, 0);
    circle(bullet, 0.1f);
    BRIDGE(nSetBullet)(nullptr, nullptr, bullet, true);
    BRIDGE(nSetLinearVelocity)(nullptr, nullptr, bullet, 240, 0);
    world.step(2);
    assert(b2Body_GetPosition(b2LoadBodyId(bullet)).x < 0);
    assert(b2World_GetContactEvents(world.id).beginCount == 1);
}

void sensorPassage() {
    World world;
    jlong sensor = world.body(0, 0, 0, 0);
    jlong mover = world.body(2, -1, 0, 0);
    BRIDGE(nAddCircle)(nullptr, nullptr, sensor, 1, 0, 0, 1, -1, true, 0, 0, 0.6f);
    circle(mover, 0.2f);
    BRIDGE(nSetLinearVelocity)(nullptr, nullptr, mover, 2, 0);
    int began = 0;
    int ended = 0;
    for (int i = 0; i < 60; ++i) {
        world.step();
        b2SensorEvents events = b2World_GetSensorEvents(world.id);
        began += events.beginCount;
        ended += events.endCount;
        assert(b2World_GetContactEvents(world.id).beginCount == 0);
    }
    assert(b2Body_GetPosition(b2LoadBodyId(mover)).x > 0.9f);
    assert(began == 1 && ended == 1);
}

}

int main() {
    b2Version version = b2GetVersion();
    assert(version.major == 3 && version.minor == 2 && version.revision == 0);
    assert(!b2IsDoublePrecision());
    joints();
    rotationLocks();
    materials();
    continuousCollision();
    sensorPassage();
}
