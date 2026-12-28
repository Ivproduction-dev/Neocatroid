package org.catrobat.catroid.raptor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.GdxNativesLoader;

import org.catrobat.catroid.raptor.culling.Render3Culling;
import org.catrobat.catroid.raptor.render3.Render3Pipeline;
import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Map;

import static org.catrobat.catroid.test.utils.Reflection.setPrivateField;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class RenderBoundsTest {
    @BeforeClass
    public static void loadGdx() {
        GdxNativesLoader.load();
    }

    @Test
    public void reuseBoundsUntilTransformOrGeometryChanges() throws ReflectiveOperationException {
        ThreeDManager engine = new ThreeDManager();
        Box instance = new Box(1f);
        objects(engine).put("box", instance);
        BoundingBox local = engine.getObjectBounds("box");
        BoundingBox world = engine.getWorldBounds("box", instance);
        assertSame(world, engine.getWorldBounds("box", instance));
        assertEquals(1, instance.calculations);
        instance.transform.setToTranslation(8f, 2f, 1f);
        assertEquals(8f, engine.getWorldBounds("box", instance).getCenterX(), 0.0001f);
        assertEquals(0f, local.getCenterX(), 0.0001f);
        assertEquals(1, instance.calculations);
        instance.radius = 3f;
        engine.invalidateBounds("box");
        assertNotSame(local, engine.getObjectBounds("box"));
        assertEquals(6f, engine.getObjectBounds("box").getWidth(), 0f);
        assertEquals(2, instance.calculations);
    }

    @Test
    public void modelRemovalReleasesLodAndBoundsBeforeIdIsReused() throws ReflectiveOperationException {
        ThreeDManager engine = new ThreeDManager();
        assertFalse(engine.isRender3Enabled());
        objects(engine).put("tree", new Box(3f));
        engine.enableRender3(true);
        Object pipeline = field(engine, "render3Pipeline");
        assertTrue(((Map<?, ?>) field(pipeline, "lodGroups")).containsKey("tree"));
        engine.removeModelOnly("tree");
        assertTrue(((Map<?, ?>) field(pipeline, "lodGroups")).isEmpty());
        assertTrue(((Map<?, ?>) field(pipeline, "rawBounds")).isEmpty());
        assertTrue(((Map<?, ?>) field(engine, "boundsInstances")).isEmpty());
        objects(engine).put("tree", new Box(1f));
        assertEquals(2f, engine.getObjectBounds("tree").getWidth(), 0f);
        engine.enableRender3(false);
        assertFalse(engine.isRender3Enabled());
    }

    @Test
    public void textureCameraDrawsWithoutChangingMainCameraLodOrLighting() throws Exception {
        ThreeDManager engine = new ThreeDManager();
        PerspectiveCamera main = new PerspectiveCamera(60f, 640, 480);
        PerspectiveCamera secondary = new PerspectiveCamera(60f, 256, 256);
        secondary.position.z = 500f;
        FrameBuffer target = mock(FrameBuffer.class);
        when(target.getWidth()).thenReturn(256);
        when(target.getHeight()).thenReturn(256);
        Render3Pipeline pipeline = mock(Render3Pipeline.class);
        net.mgsx.gltf.scene3d.scene.SceneManager renderer = mock(net.mgsx.gltf.scene3d.scene.SceneManager.class);
        Graphics graphics = Gdx.graphics;
        GL20 gl = Gdx.gl;
        try {
            Gdx.graphics = mock(Graphics.class);
            Gdx.gl = mock(GL20.class);
            setPrivateField(engine, "initialized", true);
            setPrivateField(engine, "camera", main);
            setPrivateField(engine, "sceneManager", renderer);
            setPrivateField(engine, "realisticMode", true);
            setPrivateField(engine, "render3Mode", true);
            setPrivateField(engine, "render3Pipeline", pipeline);
            engine.renderSceneForCustomCamera(secondary, target, false);
            verify(renderer).renderColors();
            verify(target).end();
            verifyNoInteractions(pipeline);
            assertSame(main, engine.getCamera());
        } finally {
            Gdx.gl = gl;
            Gdx.graphics = graphics;
            setPrivateField(engine, "sceneManager", null);
            engine.dispose();
        }
    }

    @Test
    public void cullingUsesTheCurrentCameraAndKeepsUnknownBounds() {
        PerspectiveCamera camera = new PerspectiveCamera(60f, 1000, 500);
        camera.far = 100f;
        camera.update();
        BoundingBox box = new BoundingBox(new Vector3(-1, -1, -6), new Vector3(1, 1, -4));
        assertTrue(Render3Culling.shouldRender(camera, box, 1f));
        assertFalse(Render3Culling.shouldRender(camera, box, 1000f));
        camera.direction.set(Vector3.Z);
        camera.update();
        assertFalse(Render3Culling.shouldRender(camera, box, 0f));
        assertTrue(Render3Culling.shouldRender(camera, null, 0f));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, ModelInstance> objects(ThreeDManager engine) throws ReflectiveOperationException {
        return (Map<String, ModelInstance>) field(engine, "sceneObjects");
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static class Box extends ModelInstance {
        float radius;
        int calculations;

        Box(float radius) {
            super(new Model());
            this.radius = radius;
        }

        @Override
        public BoundingBox calculateBoundingBox(BoundingBox out) {
            calculations++;
            return out.set(new Vector3(-radius, -radius, -radius), new Vector3(radius, radius, radius));
        }
    }
}
