package org.catrobat.catroid.raptor;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RenderFrameTest {
    private final RenderFrame frame = new RenderFrame();

    @Test
    public void scaleAndAspectFitInsideLandscapeAndPortrait() {
        assertSize(1920, 1080, 0.5f, 0, 960, 540);
        assertSize(1920, 1080, 0.5f, 1, 720, 540);
        assertSize(1080, 1920, 1f, 2, 1080, 607);
        assertSize(1080, 1920, 0.5f, 3, 540, 540);
        assertSize(1, 1, 0.05f, 2, 1, 1);
    }

    @Test
    public void onlyUnscaledUncappedRenderingCanBypassFrameBuffer() {
        assertFalse(RenderFrame.needsBuffer(false, 1f, 0, 0));
        assertTrue(RenderFrame.needsBuffer(false, 1f, 0, 24));
        assertTrue(RenderFrame.needsBuffer(false, 0.8f, 0, 0));
        assertTrue(RenderFrame.needsBuffer(false, 1f, 1, 0));
        assertTrue(RenderFrame.needsBuffer(true, 1f, 0, 0));
    }

    @Test
    public void capReusesFramesAndInvalidationForcesFreshFrame() {
        assertTrue(frame.shouldRender(1f / 60f, 30, false));
        assertFalse(frame.shouldRender(1f / 60f, 30, true));
        assertTrue(frame.shouldRender(1f / 60f, 30, true));
        assertTrue(frame.shouldRender(0f, 30, false));
        assertFalse(frame.shouldRender(0f, 30, true));
        assertTrue(frame.shouldRender(0f, 0, true));
    }

    private void assertSize(int width, int height, float scale, int mode, int expectedWidth, int expectedHeight) {
        frame.resize(width, height, scale, mode);
        assertEquals(expectedWidth, frame.width);
        assertEquals(expectedHeight, frame.height);
    }
}
