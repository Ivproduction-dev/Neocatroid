package org.catrobat.catroid.raptor;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.model.MeshPart;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.physics.bullet.collision.Collision;
import com.badlogic.gdx.physics.bullet.dynamics.btRigidBody;
import com.badlogic.gdx.utils.GdxNativesLoader;

import org.catrobat.catroid.test.utils.Reflection;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.catrobat.catroid.test.utils.Reflection.getPrivateField;
import static org.catrobat.catroid.test.utils.Reflection.invokeMethod;
import static org.catrobat.catroid.test.utils.Reflection.setPrivateField;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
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
        engine.setPosition("a", 2, 0, 0);
        engine.setRotation("a", 0, 0, 0);
        assertFalse(body.isActive());
        engine.setWorldTransform("a", new Matrix4().setToTranslation(3, 0, 0));
        assertTrue(body.isActive());
        assertEquals(3f, body.getWorldTransform().val[Matrix4.M03], 0f);
    }

    @Test
    public void blockValuesAreVisibleBeforeTheNextHierarchyUpdate() throws Exception {
        Object previous = getPrivateField(SceneManager.class, "instance");
        try {
            setPrivateField(engine, "initialized", true);
            SceneManager scene = new SceneManager(engine);
            GameObject parent = scene.createGameObject("parent");
            GameObject child = scene.createGameObject("child");
            addModel(parent.id, 0);
            addModel(child.id, 0);
            scene.setParentInternal(child, parent);
            scene.update(0f);
            engine.setPosition(parent.id, 10, 0, 0);
            assertEquals(0f, engine.getPositionX(child.id), 0f);
            scene.update(0f);
            assertEquals(10f, engine.getPositionX(child.id), 0f);
            for (int i = 0; i < 2; i++) {
                engine.setPosition(child.id, 3, 0, 0);
                assertEquals(3f, engine.getPositionX(child.id), 0f);
                scene.update(0f);
                assertEquals(13f, engine.getPositionX(child.id), 0f);
            }
            engine.setRotation(parent.id, 30, 0, 0);
            scene.update(0f);
            engine.setRotation(child.id, 15, 0, 0);
            assertEquals(15f, engine.getRotationYaw(child.id), 0.001f);
            scene.update(0f);
            assertEquals(45f, engine.getRotationYaw(child.id), 0.001f);
            scene.setScale(parent, new Vector3(2, 2, 2));
            engine.setScale(child.id, 3, 3, 3);
            assertEquals(3f, engine.getScaleX(child.id), 0.001f);
            assertEquals(1f, child.transform.scale.x, 0f);
            scene.update(0f);
            assertEquals(2f, engine.getScaleX(child.id), 0.001f);
        } finally {
            setPrivateField(SceneManager.class, "instance", previous);
        }
    }

    @Test
    public void blockPoseIsReadBackFromDynamicBodiesButComposedForStaticOnes() throws Exception {
        Object previous = getPrivateField(SceneManager.class, "instance");
        try {
            engine.initPhysics();
            setPrivateField(engine, "initialized", true);
            SceneManager scene = new SceneManager(engine);
            GameObject parent = scene.createGameObject("parent");
            for (ThreeDManager.PhysicsState type : new ThreeDManager.PhysicsState[]{
                    ThreeDManager.PhysicsState.DYNAMIC, ThreeDManager.PhysicsState.STATIC}) {
                GameObject child = scene.createGameObject(type.name());
                scene.setParentInternal(child, parent);
                addModel(child.id, 0f);
                PhysicsComponent physics = new PhysicsComponent();
                physics.state = type;
                physics.colliders.add(new ColliderShapeData());
                engine.setPhysicsStateFromComponent(child.id, physics);
            }
            scene.setPosition(parent, new Vector3(10, 0, 0));
            engine.setPosition("DYNAMIC", 3, 0, 0);
            engine.setPosition("STATIC", 3, 0, 0);
            assertEquals(3f, engine.getPhysicsBody("STATIC").getWorldTransform().val[Matrix4.M03], 0f);
            scene.update(0f);
            assertEquals(13f, engine.getPositionX("STATIC"), 0f);
            assertEquals(3f, engine.getPositionX("DYNAMIC"), 0f);
            assertEquals(-7f, scene.findGameObject("DYNAMIC").transform.position.x, 0f);
            engine.setPosition(parent.id, 20, 0, 0);
            engine.setPosition("DYNAMIC", 4, 0, 0);
            assertEquals(4f, engine.getPositionX("DYNAMIC"), 0f);
            scene.update(0f);
            assertEquals(14f, engine.getPositionX("DYNAMIC"), 0f);
            assertEquals(14f, engine.getPhysicsBody("DYNAMIC").getWorldTransform().val[Matrix4.M03], 0f);
            assertEquals(23f, engine.getPositionX("STATIC"), 0f);
            engine.setScale("STATIC", 3, 3, 3);
            scene.update(0f);
            assertEquals(1f, engine.getScaleX("STATIC"), 0f);
            assertEquals(3f, engine.getPhysicsBody("STATIC").getCollisionShape().getLocalScaling().x, 0f);
        } finally {
            setPrivateField(SceneManager.class, "instance", previous);
        }
    }

    @Test
    public void scalePreservesBodyVelocityAndConstraint() throws Exception {
        engine.initPhysics();
        btRigidBody body = addBody("wheel", 0);
        addBody("car", 4);
        engine.setVelocity("wheel", 7, 0, 0);
        assertTrue(engine.createFixedConstraintWeld("axle", "car", "wheel"));
        engine.setScale("wheel", 2, 2, 2);
        assertSame(body, engine.getPhysicsBody("wheel"));
        assertEquals(2f, body.getCollisionShape().getLocalScaling().x, 0f);
        assertEquals(7f, body.getLinearVelocity().x, 0f);
        assertEquals(1, engine.getDynamicsWorld().getNumConstraints());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void meshColliderUsesNodeOffsetOnceAfterMovingTheObject() throws Exception {
        engine.initPhysics();
        setPrivateField(engine, "camera", new PerspectiveCamera());
        ModelInstance instance = addModel("road", 10);
        Mesh mesh = new Mesh(Mesh.VertexDataType.VertexArray, true, 3, 3, VertexAttribute.Position());
        try {
            mesh.setVertices(new float[]{0, -1, -1, 0, 1, -1, 0, 0, 1});
            mesh.setIndices(new short[]{0, 1, 2});
            Node node = new Node();
            node.translation.set(2, 0, 0);
            node.parts.add(new NodePart(new MeshPart("wall", mesh, 0, 3, GL20.GL_TRIANGLES), new Material()));
            instance.nodes.add(node);
            ((Set<String>) getPrivateField(engine, "gltfObjectIds")).add("road");
            engine.setPhysicsState("road", ThreeDManager.PhysicsState.MESH_STATIC, 0f);
            engine.castRay("hit", Vector3.Zero, Vector3.X);
            assertEquals(12f, engine.getRayHitPointX("hit"), 0.001f);
            engine.setPosition("road", 20, 0, 0);
            engine.castRay("hit", Vector3.Zero, Vector3.X);
            assertEquals(22f, engine.getRayHitPointX("hit"), 0.001f);
        } finally {
            mesh.dispose();
        }
    }

    @Test
    public void renameKeepsAttachmentsAndRemovalReleasesThem() throws Exception {
        addModel("rig", 1);
        addModel("tool", 2);
        engine.attachObjectToCamera("rig", 3f, 0f, 0f);
        engine.attachObjectToBone("tool", "rig", "hand", 1f, 0f, 0f);
        engine.bindBoneToObject("rig", "wrist", "tool");
        AIComponent ai = new AIComponent();
        ai.mode = AIComponent.Mode.FOLLOW;
        ai.targetId = "tool";
        engine.setAI("rig", ai);

        engine.renameObject("rig", "player");
        engine.renameObject("tool", "sword");
        assertTrue(engine.hasActiveAI("player"));
        assertEquals("sword", ai.targetId);
        assertEquals("player", engine.cameraAttachments.get(0).objectId);
        assertEquals(3f, engine.cameraAttachments.get(0).localOffsetMat.val[Matrix4.M03], 0f);
        List<?> attachments = (List<?>) getPrivateField(engine, "activeAttachments");
        List<?> overrides = (List<?>) getPrivateField(engine, "boneOverrides");
        assertEquals("sword", getPrivateField(attachments.get(0), "childId"));
        assertEquals("player", getPrivateField(attachments.get(0), "parentModelId"));
        assertEquals("player", getPrivateField(overrides.get(0), "modelId"));
        assertEquals("sword", getPrivateField(overrides.get(0), "targetId"));
        engine.removeObject("player");
        assertTrue(engine.cameraAttachments.isEmpty());
        assertTrue(attachments.isEmpty());
        assertTrue(overrides.isEmpty());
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
