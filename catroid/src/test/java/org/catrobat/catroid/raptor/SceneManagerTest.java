package org.catrobat.catroid.raptor;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayDeque;
import java.util.Queue;

import static org.catrobat.catroid.test.utils.Reflection.getPrivateField;
import static org.catrobat.catroid.test.utils.Reflection.setPrivateField;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class SceneManagerTest {
    private final Queue<Runnable> tasks = new ArrayDeque<>();
    private Application previousApp;
    private Object previousManager;
    private ThreeDManager engine;
    private SceneManager scene;

    @Before
    public void setUp() throws Exception {
        previousManager = getPrivateField(SceneManager.class, "instance");
        GdxNativesLoader.load();
        previousApp = Gdx.app;
        Gdx.app = mock(Application.class);
        doAnswer(call -> {
            tasks.add(call.getArgument(0));
            return null;
        }).when(Gdx.app).postRunnable(any());
        engine = mock(ThreeDManager.class);
        when(engine.isInitialized()).thenReturn(true);
        scene = new SceneManager(engine);
    }

    @After
    public void tearDown() throws Exception {
        Gdx.app = previousApp;
        setPrivateField(SceneManager.class, "instance", previousManager);
    }

    private void flush() {
        while (!tasks.isEmpty()) tasks.remove().run();
    }

    private FileHandle file(String json) {
        FileHandle handle = mock(FileHandle.class);
        when(handle.exists()).thenReturn(true);
        when(handle.readString()).thenReturn(json);
        return handle;
    }

    @Test
    public void componentLookupSurvivesReplacementRemovalAndRoundTrip() {
        GameObject go = new GameObject("source");
        assertNull(go.getComponent(AudioComponent.class));
        go.addComponent(new AudioComponent());
        assertNotNull(go.getComponent(AudioComponent.class));
        AudioComponent replacement = new AudioComponent();
        go.components.set(0, replacement);
        assertSame(replacement, go.getComponent(AudioComponent.class));
        String json = scene.getJson().toJson(go);
        assertFalse(json.contains("ComponentList"));
        GameObject restored = scene.getJson().fromJson(GameObject.class, json);
        assertNotNull(restored.getComponent(AudioComponent.class));
        restored.components.removeIf(c -> c instanceof AudioComponent);
        assertNull(restored.getComponent(AudioComponent.class));
    }

    @Test
    public void renameAndDuplicateKeepInternalTargetsInTheirOwnHierarchy() {
        GameObject root = scene.createGameObject("actor");
        GameObject child = scene.createGameObject("target");
        scene.setParentInternal(child, root);
        AIComponent ai = new AIComponent();
        ai.targetId = child.id;
        root.addComponent(ai);
        ParticleSystem3DComponent particles = new ParticleSystem3DComponent();
        ParticleSystem3DComponent.SubEmitterEntry entry = new ParticleSystem3DComponent.SubEmitterEntry();
        entry.subEmitterObjectId = child.id;
        particles.subEmitters.entries.add(entry);
        root.addComponent(particles);
        assertTrue(scene.renameGameObject(child, "spark"));
        assertEquals("spark", ai.targetId);
        assertEquals("spark", entry.subEmitterObjectId);
        GameObject copy = scene.duplicateGameObject(root);
        String newTarget = copy.childrenIds.get(0);
        assertFalse(child.id.equals(newTarget));
        assertEquals(newTarget, copy.getComponent(AIComponent.class).targetId);
        assertEquals(newTarget, copy.getComponent(ParticleSystem3DComponent.class)
                .subEmitters.entries.get(0).subEmitterObjectId);
        assertEquals("spark", entry.subEmitterObjectId);
    }

    @Test
    public void changingAndRemovingModelKeepsHierarchy() {
        GameObject parent = scene.createGameObject("parent");
        GameObject child = scene.createGameObject("child");
        scene.setParentInternal(child, parent);
        when(engine.objectExists(parent.id)).thenReturn(true);
        scene.setRenderComponent(parent, "primitive:cube");
        flush();
        scene.removeRenderComponent(parent);
        flush();
        verify(engine, times(2)).removeModelOnly(parent.id);
        verify(engine, never()).removeObject(anyString());
        assertSame(child, scene.findGameObject(child.id));
        assertEquals(parent.id, child.parentId);
        assertTrue(parent.childrenIds.contains(child.id));
    }

    @Test
    public void editorDoesNotAutoplayAndInactiveParentsStopSound() {
        scene.setEditorMode(true);
        GameObject parent = scene.createGameObject("parent");
        GameObject child = scene.createGameObject("source");
        scene.setParentInternal(child, parent);
        AudioComponent audio = new AudioComponent();
        audio.soundFileName = "a.wav";
        audio.startDelay = 1f;
        child.addComponent(audio);
        scene.update(3f);
        assertFalse(audio.hasStarted);
        assertEquals(0f, audio.delayTimer, 0f);
        scene.setEditorMode(false);
        scene.update(1f);
        assertTrue(audio.hasStarted);
        scene.setObjectActive(parent, false);
        verify(engine).setObjectVisibility(child.id, false);
        verify(engine).stopAttachedSounds(child.id);
        scene.setObjectActive(parent, true);
        scene.update(0.5f);
        assertFalse(audio.hasStarted);
        scene.update(0.5f);
        assertTrue(audio.hasStarted);
        scene.rebuildGameObject(child);
        flush();
        assertFalse(audio.hasStarted);
        verify(engine, times(2)).stopAttachedSounds(child.id);
        scene.removeGameObject(child);
        flush();
        verify(engine, times(3)).stopAttachedSounds(child.id);
    }

    @Test
    public void additiveImportsReserveNamesBeforeBuildingAndRestoreWorldPhysics() {
        scene.createGameObject("Box");
        SceneData data = new SceneData();
        data.shadowResolution = 2;
        data.ambientIntensity = 0.75f;
        GameObject parent = new GameObject("Box");
        GameObject child = new GameObject("Box (1)");
        parent.childrenIds.add(child.id);
        child.parentId = parent.id;
        parent.transform.position.x = 12;
        child.transform.position.x = 3;
        PhysicsComponent physics = new PhysicsComponent();
        physics.state = ThreeDManager.PhysicsState.MESH_STATIC;
        child.addComponent(physics);
        data.gameObjects.add(child, parent);
        FileHandle file = file(scene.getJson().toJson(data));
        scene.loadAndAddScene(file);
        scene.loadAndAddScene(file);
        flush();
        assertTrue(scene.isLoading());
        for (int i = 0; i < 4 && scene.isLoading(); i++) scene.update(0f);
        assertFalse(scene.isLoading());
        assertEquals(5, scene.getAllGameObjects().size());
        assertEquals(0.75f, scene.ambientIntensity, 0f);
        verify(engine, times(2)).setShadowsEnabled(false);
        int childCount = 0;
        for (GameObject go : scene.getAllGameObjects().values()) {
            if (go.parentId == null) continue;
            childCount++;
            assertTrue(scene.findGameObject(go.parentId).childrenIds.contains(go.id));
            assertEquals(15f, go.transform.worldTransform.getTranslation(new Vector3()).x, 0f);
            verify(engine).setPhysicsState(go.id, physics.state, physics.shape, physics.mass, go.transform.worldTransform);
        }
        assertEquals(2, childCount);
    }

    @Test
    public void replacementCancelsQueuedObjectsAndKeepsDisabledShadowsOnSave() {
        SceneData previous = new SceneData();
        previous.gameObjects.add(new GameObject("stale"));
        scene.queueScene(previous);
        assertTrue(scene.isLoading());
        SceneData next = new SceneData();
        next.shadowSize = 1f;
        next.useCSM = true;
        next.csmSplitFactor = 8f;
        scene.loadSceneFromData(next);
        scene.update(0f);
        assertFalse(scene.isLoading());
        assertNull(scene.findGameObject("stale"));
        verify(engine, never()).setWorldTransform(eq("stale"), any());
        verify(engine).setShadowsEnabled(false);
        SceneData saved = scene.getCurrentSceneData();
        assertEquals(1f, saved.shadowSize, 0f);
        assertTrue(saved.useCSM);
        assertEquals(8f, saved.csmSplitFactor, 0f);
    }

    @Test
    public void queuedEditsDoNotRecreateRemovedPhysicsOrAReusedId() {
        GameObject original = scene.createGameObject("first");
        PhysicsComponent physics = new PhysicsComponent();
        original.addComponent(physics);
        scene.setPhysicsComponent(original, physics);
        scene.removePhysicsComponent(original);
        flush();
        assertNull(original.getComponent(PhysicsComponent.class));
        verify(engine).removePhysicsBody(original.id);
        scene.rebuildGameObject(original);
        scene.removeGameObject(original);
        GameObject replacement = scene.createGameObject(original.id);
        flush();
        verify(engine, never()).setWorldTransform(eq(original.id), any());
        assertSame(replacement, scene.findGameObject(original.id));
    }

    @Test
    public void nullSceneOrDisposedEngineDoesNotClearLiveScene() {
        GameObject go = scene.createGameObject("keep");
        scene.loadAndReplaceScene(file("null"));
        flush();
        scene.loadAndReplaceScene(file("{}"));
        scene.rebuildGameObject(go);
        when(engine.isDisposed()).thenReturn(true);
        flush();
        scene.update(1f);
        verify(engine, never()).clearScene();
        verify(engine, never()).setWorldTransform(anyString(), any());
        assertSame(go, scene.findGameObject(go.id));
    }

    @Test
    public void worldQueriesDoNotConsumePendingParentOrChildEdits() {
        GameObject parent = scene.createGameObject("parent");
        GameObject child = scene.createGameObject("child");
        scene.setParentInternal(child, parent);
        scene.update(0f);
        clearInvocations(engine);
        scene.update(0f);
        verify(engine, never()).setWorldTransform(anyString(), any());
        parent.transform.position.x = 4f;
        child.transform.position.y = 2f;
        scene.updateWorldTransforms();
        scene.update(0f);
        verify(engine).setWorldTransform(eq(child.id), any(Matrix4.class));
        assertEquals(new Vector3(4f, 2f, 0f), child.transform.worldTransform.getTranslation(new Vector3()));
    }

    @Test
    public void boneAttachmentPreservesLocalScaleAndUpdatesDescendants() {
        GameObject parent = scene.createGameObject("root");
        GameObject child = scene.createGameObject("tool");
        GameObject tip = scene.createGameObject("tip");
        scene.setParentInternal(child, parent);
        scene.setParentInternal(tip, child);
        parent.transform.position.x = 10f;
        child.transform.scale.set(2f, 2f, 2f);
        tip.transform.position.x = 1f;
        Model model = new Model();
        Node node = new Node();
        node.id = "hand";
        node.translation.x = 5f;
        model.nodes.add(node);
        ModelInstance instance = new ModelInstance(model);
        instance.transform.setToTranslation(20f, 0f, 0f);
        when(engine.getModelInstance("rig")).thenReturn(instance);
        scene.attachObjectToBone(child.id, "rig", "hand", 1f, 0f, 0f);
        scene.update(0f);
        assertEquals(16f, child.transform.position.x, 0.001f);
        assertEquals(28f, tip.transform.worldTransform.getTranslation(new Vector3()).x, 0.001f);
        assertEquals(2f, child.transform.scale.x, 0f);
    }
}
