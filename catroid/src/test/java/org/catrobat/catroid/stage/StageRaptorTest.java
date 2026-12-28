package org.catrobat.catroid.stage;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.scenes.scene2d.Stage;

import org.catrobat.catroid.content.AfterUpdateScript;
import org.catrobat.catroid.content.BeforeUpdateScript;
import org.catrobat.catroid.content.GlobalManager;
import org.catrobat.catroid.content.RenderTextureManager;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.actions.CreateCubeAction;
import org.catrobat.catroid.content.actions.ScriptSequenceAction;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.physics.IPhysicsWorld;
import org.catrobat.catroid.raptor.SceneManager;
import org.catrobat.catroid.raptor.ThreeDManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.InOrder;

import java.lang.ref.WeakReference;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.catrobat.catroid.test.utils.Reflection.getPrivateField;
import static org.catrobat.catroid.test.utils.Reflection.invokeMethod;
import static org.catrobat.catroid.test.utils.Reflection.setPrivateField;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class StageRaptorTest {
	private final Graphics previousGraphics = Gdx.graphics;
	private final GL20 previousGl = Gdx.gl;
	private final GL20 previousGl20 = Gdx.gl20;
	private final WeakReference<StageActivity> previousActivity = StageActivity.activeStageActivity;
	private final Object previousListener = StageListenerHolder.INSTANCE.getListener();
	private final SceneManager previousScene = SceneManager.getInstance();
	private final boolean previousRender = RenderTextureManager.INSTANCE.isMain3DRenderEnabled();
	private final float previousScale = GlobalManager.Companion.getGameTimeScale();
	private final ThreeDManager engine = mock(ThreeDManager.class);
	private final StageActivity activity = mock(StageActivity.class);
	private final Stage stage = mock(Stage.class);
	private final Stage ui = mock(Stage.class);
	private StageListener listener;

	@Before public void setUp() throws Exception {
		Gdx.graphics = mock(Graphics.class);
		Gdx.gl = Gdx.gl20 = mock(GL20.class);
		when(Gdx.graphics.getDeltaTime()).thenReturn(0.25f);
		doAnswer(call -> {
			call.<IntBuffer>getArgument(1).put(0, 16);
			return null;
		}).when(Gdx.gl).glGetIntegerv(eq(GL20.GL_MAX_TEXTURE_IMAGE_UNITS), any(IntBuffer.class));
		when(engine.isInitialized()).thenReturn(true);
		RenderTextureManager.INSTANCE.setMain3DRenderEnabled(true);
		GlobalManager.Companion.setGameTimeScale(1f);
		listener = new StageListener(() -> engine);
		activity.stageListener = listener;
		StageActivity.activeStageActivity = new WeakReference<>(activity);
		Scene scene = new Scene();
		scene.firstStart = false;
		OrthographicCamera camera = new OrthographicCamera();
		listener.cameraPositioner = new CameraPositioner(camera, 50, 50);
		listener.shapeRenderer = mock(ShapeRenderer.class);
		setPrivateField(listener, "camera", camera);
		setPrivateField(listener, "scene", scene);
		setPrivateField(listener, "batch", mock(Batch.class));
		setPrivateField(listener, "stage", stage);
		setPrivateField(listener, "uiStage", ui);
		setPrivateField(listener, "physicsWorld", mock(IPhysicsWorld.class));
		setPrivateField(listener, "deltaActionTimeDivisor", 1f);
		listener.setPaused(false);
	}

	@After public void tearDown() throws Exception {
		Gdx.graphics = previousGraphics;
		Gdx.gl = previousGl;
		Gdx.gl20 = previousGl20;
		StageActivity.activeStageActivity = previousActivity;
		StageListenerHolder.INSTANCE.setListener(previousListener);
		RenderTextureManager.INSTANCE.setMain3DRenderEnabled(previousRender);
		GlobalManager.Companion.setGameTimeScale(previousScale);
		setPrivateField(SceneManager.class, "instance", new WeakReference<>(previousScene));
	}

	@Test public void twoDimensionalFrameAndWorkerLookupKeepEngineCold() throws Exception {
		listener.render();
		verify(ui).draw();
		FutureTask<SceneManager> lookup = new FutureTask<>(listener::getSceneManager);
		new Thread(lookup).start();
		assertNull(lookup.get(2, TimeUnit.SECONDS));
		assertFalse(listener.isThreeDInitializationFailed());
		verifyNoInteractions(engine);
		verify(Gdx.gl, never()).glGetIntegerv(eq(GL20.GL_MAX_TEXTURE_IMAGE_UNITS), any(IntBuffer.class));
	}

	@Test public void firstSceneLookupInitializesOnceAndSceneSwitchReleasesOnce() throws Exception {
		listener.render();
		SceneManager scene = listener.getSceneManager();
		assertNotNull(scene);
		assertSame(engine, scene.engine);
		assertSame(engine, listener.getThreeDManager());
		assertSame(scene, listener.getSceneManager());
		verify(engine).init();
		invokeMethod(listener, "leaveScene");
		invokeMethod(listener, "leaveScene");
		verify(engine).dispose();
		assertNull(getPrivateField(listener, "threeDManager"));
		assertNull(getPrivateField(listener, "sceneManager"));
	}

	@Test public void firstBlockCreatesItsObjectInTheSameFrame() {
		CreateCubeAction action = new CreateCubeAction();
		action.scope = new Scope(null, new Sprite("player"), null);
		action.objectId = new Formula("cube");
		doAnswer(call -> {
			action.act(0f);
			return null;
		}).when(stage).act(anyFloat());
		listener.render();
		InOrder order = inOrder(engine);
		order.verify(engine).init();
		order.verify(engine).createCube("cube");
		order.verify(engine).update(0.25f);
		order.verify(engine).render();
	}

	@Test public void firstFormulaReadsTheInitializedEngineImmediately() {
		listener.render();
		when(engine.getPositionX("cube")).thenReturn(42f);
		FormulaElement name = new FormulaElement(FormulaElement.ElementType.STRING, "cube", null);
		FormulaElement position = new FormulaElement(FormulaElement.ElementType.FUNCTION,
				Functions.GET_3D_POSITION_X.name(), null, name, null);
		Scope scope = new Scope(null, new Sprite("player"), null);
		assertEquals(42.0, ((Number) position.interpretRecursive(scope)).doubleValue(), 0.0);
		verify(engine).init();
	}

	@Test public void unavailableContextCanBeRetriedOnTheNextGlFrame() {
		listener.render();
		Gdx.gl = mock(GL20.class);
		assertNull(listener.getThreeDManager());
		assertFalse(listener.isThreeDInitializationFailed());
		verify(engine, never()).init();
		Gdx.gl = Gdx.gl20;
		listener.render();
		assertSame(engine, listener.getThreeDManager());
	}

	@Test public void failedInitializationDisposesPartialEngineWithoutPublishingIt() throws Exception {
		listener.render();
		doThrow(new IllegalStateException("initialization failed")).when(engine).init();
		assertNull(listener.getSceneManager());
		assertTrue(listener.isThreeDInitializationFailed());
		assertNull(listener.getThreeDManager());
		verify(engine).init();
		verify(engine).dispose();
		verify(engine, never()).setSceneManager(any(SceneManager.class));
		invokeMethod(listener, "leaveScene");
		assertFalse(listener.isThreeDInitializationFailed());
	}

	@Test public void restartRequestKeepsEngineUntilRenderThreadCleanup() throws Exception {
		listener.render();
		assertSame(engine, listener.getThreeDManager());
		listener.reloadProject(null);
		verify(engine, never()).dispose();
		assertSame(engine, getPrivateField(listener, "threeDManager"));
		invokeMethod(listener, "releaseProjectRendering");
		verify(engine).dispose();
		assertNull(getPrivateField(listener, "threeDManager"));
	}

	@Test public void disabledMainRenderStillUpdatesAndRunsGlobalFrameEventsOnce() throws Exception {
		listener.render();
		listener.getThreeDManager();
		RenderTextureManager.INSTANCE.setMain3DRenderEnabled(false);
		GlobalManager.Companion.setGameTimeScale(0.5f);
		Sprite global = mock(Sprite.class);
		BeforeUpdateScript beforeScript = new BeforeUpdateScript();
		AfterUpdateScript afterScript = new AfterUpdateScript();
		ScriptSequenceAction before = mock(ScriptSequenceAction.class);
		ScriptSequenceAction after = mock(ScriptSequenceAction.class);
		when(global.getScriptList()).thenReturn(Arrays.asList(beforeScript, afterScript));
		when(global.createSequenceAction(beforeScript)).thenReturn(before);
		when(global.createSequenceAction(afterScript)).thenReturn(after);
		when(before.act(anyFloat())).thenReturn(true);
		when(after.act(anyFloat())).thenReturn(true);
		setPrivateField(listener, "globalSceneSprites", Collections.singletonList(global));
		setPrivateField(listener, "sprites", new StageSprites(Collections.singletonList(global)));
		setPrivateField(listener, "beforeUpdateCacheDirty", true);
		setPrivateField(listener, "afterUpdateCacheDirty", true);
		setPrivateField(listener, "deltaActionTimeDivisor", 1f);
		listener.render();
		InOrder order = inOrder(stage, ui, engine, before, after);
		order.verify(stage).act(0.025f);
		order.verify(engine).update(0.125f);
		order.verify(before).act(0.125f);
		order.verify(stage).draw();
		order.verify(ui).draw();
		order.verify(after).act(0.125f);
		verify(engine, never()).render();
		verify(before).restart();
		verify(after).restart();
	}
}
