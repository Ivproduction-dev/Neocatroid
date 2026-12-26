package org.catrobat.catroid.neo3d;

import org.catrobat.catroid.neo3d.backend.Neo3DNullBackend;
import org.catrobat.catroid.neo3d.backend.RenderDispatcher;
import org.catrobat.catroid.neo3d.physics.Neo3DNullPhysicsBackend;
import org.junit.After;
import org.junit.Test;

import java.util.ArrayDeque;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class Neo3DRenderLifecycleTest {
    private final ArrayDeque<Runnable> pending = new ArrayDeque<>();
    private final Neo3DNullBackend backend = new Neo3DNullBackend();
    private boolean onRenderThread;
    private final RenderDispatcher dispatcher = command -> {
        if (onRenderThread) {
            command.run();
        } else {
            pending.add(command);
        }
    };

    @After
    public void tearDown() {
        Neo3DFacade.uninstall();
    }

    @Test
    public void queuedSceneAndFrameAreDroppedAfterStageCloses() {
        backend.initialize(null);
        Neo3DEngine engine = new Neo3DEngine(backend, new Neo3DNullPhysicsBackend(), dispatcher);
        Neo3DScene scene = engine.createScene("stage");
        engine.createObject(scene.getId(), "cube");
        engine.update(scene.getId(), 1f / 60f, 0L);
        assertFalse(pending.isEmpty());

        onRenderThread = true;
        engine.dispose();
        engine.dispose();
        while (!pending.isEmpty()) {
            pending.remove().run();
        }

        assertEquals(Arrays.asList("initialize", "dispose"), backend.getCallLog());
        assertEquals(0L, backend.getStats().framesRendered);
    }

    @Test
    public void offThreadDisposalReleasesBackendOnRenderThread() {
        backend.initialize(null);
        Neo3DEngine engine = new Neo3DEngine(backend, new Neo3DNullPhysicsBackend(), dispatcher);
        engine.registerScene(new Neo3DScene("preview"));
        engine.dispose();

        assertTrue(engine.isDisposed());
        assertTrue(backend.isInitialized());
        onRenderThread = true;
        while (!pending.isEmpty()) {
            pending.remove().run();
        }
        assertEquals(Arrays.asList("initialize", "dispose"), backend.getCallLog());
    }

    @Test
    public void closingPreviousStageKeepsNewEngineInstalled() {
        Neo3DEngine previous = Neo3DEngine.create(null, Neo3DEngine.BackendType.NULL);
        Neo3DEngine next = Neo3DEngine.create(null, Neo3DEngine.BackendType.NULL);
        Neo3DFacade.install(previous);
        Neo3DFacade.install(next);
        previous.dispose();
        Neo3DFacade.uninstall(previous);
        assertSame(next, Neo3DFacade.getEngineForTest());
        Neo3DFacade.uninstall(next);
        assertFalse(Neo3DFacade.isReady());
        next.dispose();
    }
}
