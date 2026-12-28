package org.catrobat.catroid.raptor;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.physics.bullet.collision.Collision;
import com.badlogic.gdx.physics.bullet.dynamics.btRigidBody;
import com.badlogic.gdx.utils.GdxNativesLoader;

import org.catrobat.catroid.test.utils.Reflection;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.Map;

import static org.catrobat.catroid.test.utils.Reflection.getPrivateField;
import static org.catrobat.catroid.test.utils.Reflection.invokeMethod;
import static org.catrobat.catroid.test.utils.Reflection.setPrivateField;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RaptorBehaviorTest {
    private final ThreeDManager engine = new ThreeDManager();

    @BeforeClass
    public static void loadGdx() {
        GdxNativesLoader.load();
    }

    @After
    public void release() {
        engine.dispose();
    }

    @SuppressWarnings("unchecked")
    private ModelInstance addModel(String id, float x) throws Exception {
        ModelInstance instance = new ModelInstance(new Model());
        instance.transform.setToTranslation(x, 0, 0);
        ((Map<String, ModelInstance>) getPrivateField(engine, "sceneObjects")).put(id, instance);
        return instance;
    }

    private btRigidBody addBody(String id, float x) throws Exception {
        addModel(id, x);
        PhysicsComponent physics = new PhysicsComponent();
        physics.state = ThreeDManager.PhysicsState.DYNAMIC;
        physics.colliders.add(new ColliderShapeData());
        engine.setPhysicsStateFromComponent(id, physics);
        return engine.getPhysicsBody(id);
    }

    @Test
    public void aLightIdCanOnlyHaveOneType() {
        engine.setPointLight("sun", 1, 2, 3, 1, 1, 1, 2, 10);
        engine.setSpotLight("sun", 1, 2, 3, 0, -1, 0, 1, 1, 1, 2, 45, 0, 10);
        assertTrue(engine.getPointLights().isEmpty());
        assertTrue(engine.getSpotLights().containsKey("sun"));
        engine.setPointLight("sun", 1, 2, 3, 1, 1, 1, 2, 10);
        assertTrue(engine.getSpotLights().isEmpty());
        assertTrue(engine.removePBRLight("sun"));
        assertFalse(engine.removePBRLight("sun"));
    }

    @Test
    public void removingAnUnknownIdDoesNotRequireASceneManager() {
        assertFalse(engine.removeObject("unknown"));
        engine.dispose();
        engine.dispose();
        assertTrue(engine.isDisposed());
    }

    @Test
    public void correctLookAtUsesTheWorldTargetAndKeepsScale() throws Exception {
        ModelInstance instance = addModel("car", 10);
        instance.transform.setToTranslationAndScaling(10, 3, 4, 2, 2, 2);
        engine.objectLookAtCorrect("car", 14, 3, 4);
        assertEquals(10f, engine.getPositionX("car"), 0f);
        assertEquals(2f, engine.getScaleZ("car"), 0.0001f);
        assertTrue(new Vector3(Vector3.Z).rot(instance.transform).nor().epsilonEquals(Vector3.X, 0.0001f));
        Matrix4 before = new Matrix4(instance.transform);
        engine.objectLookAtCorrect("car", 10, 3, 4);
        assertTrue(java.util.Arrays.equals(before.val, instance.transform.val));
        assertTrue(engine.removeModelOnly("car"));
        assertFalse(engine.objectExists("car"));
    }

    @Test
    public void constraintsAreSuspendedAndUnlinkedBeforeBodiesAreFreed() throws Exception {
        engine.initPhysics();
        assertEquals(20, engine.getDynamicsWorld().getSolverInfo().getNumIterations());
        addBody("a", 1);
        addBody("b", 3);
        addBody("c", 5);
        assertTrue(engine.createFixedConstraintWeld("ab", "a", "b"));
        assertTrue(engine.createPoint2PointConstraint("bc", "b", "c", Vector3.Zero, Vector3.Zero));
        engine.setObjectPhysicsState("a", false);
        assertEquals(1, engine.getDynamicsWorld().getNumConstraints());
        engine.setObjectPhysicsState("b", false);
        engine.setObjectPhysicsState("a", true);
        assertEquals(0, engine.getDynamicsWorld().getNumConstraints());
        engine.setObjectPhysicsState("b", true);
        assertEquals(2, engine.getDynamicsWorld().getNumConstraints());
        engine.removeObject("b");
        assertEquals(0, engine.getDynamicsWorld().getNumConstraints());
        assertTrue(engine.createFixedConstraintWeld("ab", "a", "c"));
    }

    @Test
    public void identicalWorldTransformLeavesBodyAsleep() throws Exception {
        engine.initPhysics();
        btRigidBody body = addBody("a", 2);
        body.setActivationState(Collision.ISLAND_SLEEPING);
        engine.setWorldTransform("a", new Matrix4().setToTranslation(2, 0, 0));
        assertFalse(body.isActive());
        engine.setWorldTransform("a", new Matrix4().setToTranslation(3, 0, 0));
        assertTrue(body.isActive());
        assertEquals(3f, body.getWorldTransform().val[Matrix4.M03], 0f);
    }

    @Test
    public void successiveRaysSeeRenamesAndClearHitsOnMiss() throws Exception {
        engine.initPhysics();
        setPrivateField(engine, "camera", new PerspectiveCamera());
        addBody("a", 2);
        engine.castRay("ray", Vector3.Zero, Vector3.X);
        assertEquals("a", engine.getRaycastHitObjectId("ray"));
        engine.renameObject("a", "b");
        engine.castRay("ray", Vector3.Zero, Vector3.X);
        assertEquals("b", engine.getRaycastHitObjectId("ray"));
        engine.castRay("ray", Vector3.Zero, Vector3.Y);
        assertFalse(engine.getRayDidHit("ray"));
        assertEquals(-1f, engine.getRaycastDistance("ray"), 0f);
    }

    @Test
    public void followWaitsForDetectionAndMoveToReadsCoordinates() throws Exception {
        engine.initPhysics();
        addModel("actor", 0);
        addModel("target", 10);
        AIComponent ai = new AIComponent();
        ai.mode = AIComponent.Mode.FOLLOW;
        ai.targetId = "target";
        ai.detectionRange = 4f;
        engine.setAI("actor", ai);
        Reflection.ParameterList frame = new Reflection.ParameterList(0.1f);
        invokeMethod(engine, "updateAIProcessing", frame);
        assertEquals(0f, engine.getPositionX("actor"), 0f);
        ai.mode = AIComponent.Mode.MOVE_TO;
        ai.targetId = "10, 0, 0";
        invokeMethod(engine, "updateAIProcessing", frame);
        assertTrue(engine.getPositionX("actor") > 0f);
        assertEquals(10f, ai.targetPos.x, 0f);
    }
}
