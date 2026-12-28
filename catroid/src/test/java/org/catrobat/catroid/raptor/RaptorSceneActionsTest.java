package org.catrobat.catroid.raptor;

import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.actions.Set3dRotationAction;
import org.catrobat.catroid.content.actions.SetActiveAction;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.stage.StageActivity;
import org.catrobat.catroid.stage.StageListener;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.ref.WeakReference;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class RaptorSceneActionsTest {
    private final StageActivity activity = mock(StageActivity.class);
    private final StageListener listener = mock(StageListener.class);
    private final ThreeDManager engine = mock(ThreeDManager.class);
    private final Scope scope = new Scope(null, new Sprite("sprite"), null);
    private WeakReference<StageActivity> previous;

    @Before
    public void attach() {
        previous = StageActivity.activeStageActivity;
        activity.stageListener = listener;
        StageActivity.activeStageActivity = new WeakReference<>(activity);
        when(listener.getThreeDManager()).thenReturn(engine);
    }

    @After
    public void restore() {
        StageActivity.activeStageActivity = previous;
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
