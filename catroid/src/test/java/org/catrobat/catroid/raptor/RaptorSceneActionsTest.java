package org.catrobat.catroid.raptor;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.GdxNativesLoader;

import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.actions.LoadSceneAction;
import org.catrobat.catroid.content.actions.LoadSceneAdditiveAction;
import org.catrobat.catroid.content.actions.Set3dRotationAction;
import org.catrobat.catroid.content.actions.SetActiveAction;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.stage.StageActivity;
import org.catrobat.catroid.stage.StageListener;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.io.File;
import java.lang.ref.WeakReference;

import static org.catrobat.catroid.test.utils.Reflection.getPrivateField;
import static org.catrobat.catroid.test.utils.Reflection.setPrivateField;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class RaptorSceneActionsTest {
    private final StageActivity activity = mock(StageActivity.class);
    private final StageListener listener = mock(StageListener.class);
    private final ThreeDManager engine = mock(ThreeDManager.class);
    private final Scope scope = new Scope(null, new Sprite("sprite"), null);
    private WeakReference<StageActivity> previous;
    private Object previousScene;
    private final Application previousApp = Gdx.app;
    private final Files previousFiles = Gdx.files;

    @Before
    public void attach() throws Exception {
        GdxNativesLoader.load();
        previousScene = getPrivateField(SceneManager.class, "instance");
        previous = StageActivity.activeStageActivity;
        activity.stageListener = listener;
        StageActivity.activeStageActivity = new WeakReference<>(activity);
        when(listener.getThreeDManager()).thenReturn(engine);
    }

    @After
    public void restore() throws Exception {
        StageActivity.activeStageActivity = previous;
        Gdx.app = previousApp;
        Gdx.files = previousFiles;
        setPrivateField(SceneManager.class, "instance", previousScene);
    }

    @Test
    public void loadWaitsForTheEngineAndSubmitsTheSceneOnce() {
        Gdx.app = mock(Application.class);
        Gdx.files = mock(Files.class);
        File file = mock(File.class);
        Project project = mock(Project.class);
        FileHandle handle = mock(FileHandle.class);
        when(project.getFile("level.rscene")).thenReturn(file);
        when(file.isFile()).thenReturn(true);
        when(file.getAbsolutePath()).thenReturn("/level.rscene");
        when(Gdx.files.absolute("/level.rscene")).thenReturn(handle);
        when(handle.exists()).thenReturn(true);
        when(handle.readString()).thenReturn("{gameObjects:[{id:box}]}");
        SceneManager scene = new SceneManager(engine);
        when(engine.isInitialized()).thenReturn(true);
        when(listener.getSceneManager()).thenReturn(null, scene);
        LoadSceneAdditiveAction add = new LoadSceneAdditiveAction();
        add.setScope(new Scope(project, scope.getSprite(), null));
        add.setFileName(new Formula("level.rscene"));
        assertFalse(add.act(0f));
        assertTrue(add.act(0f));
        assertTrue(add.act(0f));
        assertTrue(scene.isLoading());
        ArgumentCaptor<Runnable> request = ArgumentCaptor.forClass(Runnable.class);
        verify(Gdx.app).postRunnable(request.capture());
        request.getValue().run();
        assertTrue(scene.isLoading());
        scene.update(0f);
        assertFalse(scene.isLoading());
        assertNotNull(scene.findGameObject("box"));
        LoadSceneAction replace = new LoadSceneAction();
        replace.setScope(add.getScope());
        replace.setFileName(add.getFileName());
        assertTrue(replace.act(0f));
        assertTrue(scene.isLoading());
        verify(Gdx.app, times(2)).postRunnable(request.capture());
        request.getValue().run();
        assertFalse(scene.isLoading());
        verify(engine).clearScene();
    }

    @Test
    public void activeAiReceivesVisualOffsetInsteadOfBodyRotation() {
        Set3dRotationAction action = new Set3dRotationAction();
        action.scope = scope;
        action.objectId = new Formula("car");
        action.yaw = new Formula(90);
        action.pitch = new Formula(15);
        action.roll = new Formula(-30);
        when(engine.hasActiveAI("car")).thenReturn(true, false);
        action.act(0f);
        verify(engine).setModelRotationOffset("car", 90f, 15f, -30f);
        verify(engine, never()).setRotation("car", 90f, 15f, -30f);
        action.restart();
        action.act(0f);
        verify(engine).setRotation("car", 90f, 15f, -30f);
    }

    @Test
    public void activeActionPrefersExactIdEvenWhenDisplayNameDiffers() {
        SceneManager scene = mock(SceneManager.class);
        GameObject go = new GameObject("rig");
        go.name = "[Prefab] rig";
        when(listener.getSceneManager()).thenReturn(scene);
        when(scene.findGameObject("rig")).thenReturn(go);
        SetActiveAction action = new SetActiveAction();
        action.setScope(scope);
        action.setObjectName(new Formula("rig"));
        action.setActiveState(false);
        action.act(0f);
        verify(scene).setObjectActive(go, false);
    }
}
