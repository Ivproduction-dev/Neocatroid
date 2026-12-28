package org.catrobat.catroid.raptor;

import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.actions.Create3dObjectAction;
import org.catrobat.catroid.content.actions.ObjectLookAtCorrectAction;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.stage.StageActivity;
import org.catrobat.catroid.stage.StageListener;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.lang.ref.WeakReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class RaptorActionsTest {
    private final WeakReference<StageActivity> previous = StageActivity.activeStageActivity;
    private final StageActivity activity = mock(StageActivity.class);
    private final ThreeDManager engine = mock(ThreeDManager.class);
    private final StageListener listener = mock(StageListener.class);
    private final Scope scope = new Scope(null, new Sprite("sprite"), null);

    @Before
    public void attach() {
        activity.stageListener = listener;
        StageActivity.activeStageActivity = new WeakReference<>(activity);
        when(listener.getThreeDManager()).thenReturn(engine);
    }

    @After
    public void detach() {
        StageActivity.activeStageActivity = previous;
    }

    @Test
    public void createWaitsForCurrentRequestAndIgnoresAnOldCallback() {
        when(listener.getThreeDManager()).thenReturn(null, engine);
        Create3dObjectAction action = new Create3dObjectAction();
        action.setScope(scope);
        action.setObjectId(new Formula("car"));
        action.setModelPath(new Formula("car.glb"));
        assertFalse(action.act(0f));
        assertFalse(action.act(0f));
        assertFalse(action.act(0f));
        action.restart();
        assertFalse(action.act(0f));
        ArgumentCaptor<Runnable> requests = ArgumentCaptor.forClass(Runnable.class);
        verify(engine, times(2)).createObjectAsync(eq("car"), eq("car.glb"), requests.capture());
        requests.getAllValues().get(0).run();
        assertFalse(action.act(0f));
        requests.getAllValues().get(1).run();
        assertTrue(action.act(0f));
        assertEquals("models/car.glb", RaptorModelCache.pathOf("car.glb"));
        assertEquals("models/car.glb", RaptorModelCache.pathOf("assets://car.glb"));
        assertEquals("/project/car.glb", RaptorModelCache.pathOf("/project/car.glb"));
    }

    @Test
    public void correctLookAtPassesAllThreeCoordinates() {
        ObjectLookAtCorrectAction action = new ObjectLookAtCorrectAction();
        action.setScope(scope);
        action.setObjectId(new Formula("camera"));
        action.setXValue(new Formula(10));
        action.setYValue(new Formula(20));
        action.setZValue(new Formula(-30));
        action.act(1f);
        verify(engine).objectLookAtCorrect("camera", 10, 20, -30);
    }
}
