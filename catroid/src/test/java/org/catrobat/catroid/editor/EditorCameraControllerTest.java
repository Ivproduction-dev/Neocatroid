package org.catrobat.catroid.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.utils.GdxNativesLoader;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class EditorCameraControllerTest {
    private Input previousInput;
    private EditorCameraController controller;

    @Before
    public void setUp() {
        previousInput = Gdx.input;
        GdxNativesLoader.load();
        Gdx.input = mock(Input.class);
        controller = new EditorCameraController(new PerspectiveCamera(60f, 640f, 480f));
    }

    @After
    public void tearDown() {
        Gdx.input = previousInput;
    }

    @Test
    public void pcInputDoesNotEraseTouchMovementOrStickAfterReset() {
        controller.isPcMode = true;
        controller.onCameraMove(1f, 0f, 0f);
        when(Gdx.input.isKeyPressed(Input.Keys.W)).thenReturn(true, false);
        controller.update(1f);
        assertEquals(5f, controller.camera.position.x, 0f);
        assertEquals(-5f, controller.camera.position.z, 0f);
        controller.resetMotion();
        controller.update(1f);
        assertEquals(5f, controller.camera.position.x, 0f);
        assertEquals(-5f, controller.camera.position.z, 0f);
    }

    @Test
    public void keepingFingersStillDoesNotReapplyZoom() {
        controller.camera.position.z = 10f;
        controller.zoom(100f, 200f);
        controller.zoom(100f, 200f);
        assertEquals(5f, controller.camera.position.z, 0.001f);
        controller.pinchStop();
        controller.zoom(100f, 50f);
        assertEquals(10f, controller.camera.position.z, 0.001f);
    }
}
