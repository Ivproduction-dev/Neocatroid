package org.catrobat.catroid.raptor;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.GdxNativesLoader;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class RaptorModelCacheTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final Application previousApp = Gdx.app;
    private final Files previousFiles = Gdx.files;
    private final AtomicInteger checks = new AtomicInteger();
    private RaptorModelCache models;

    @Before
    public void setUp() throws Exception {
        GdxNativesLoader.load();
        Gdx.app = mock(Application.class);
        Gdx.files = mock(Files.class);
        File file = folder.newFile("car.glb");
        byte[] json = ("{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}],"
                + "\"nodes\":[{\"name\":\"root\"}]}").getBytes(StandardCharsets.UTF_8);
        int padded = (json.length + 3) & ~3;
        ByteBuffer bytes = ByteBuffer.allocate(20 + padded).order(ByteOrder.LITTLE_ENDIAN);
        bytes.putInt(0x46546c67).putInt(2).putInt(bytes.capacity());
        bytes.putInt(padded).putInt(0x4e4f534a).put(json);
        while (bytes.hasRemaining()) bytes.put((byte) ' ');
        java.nio.file.Files.write(file.toPath(), bytes.array());
        when(Gdx.files.internal("models/car.glb")).thenReturn(new FileHandle(file));
        when(Gdx.files.internal("models/missing.glb")).thenReturn(new FileHandle(new File(folder.getRoot(), "missing.glb")));
        models = new RaptorModelCache(handle -> {
            checks.incrementAndGet();
            return handle.exists();
        });
    }

    @After
    public void restore() {
        try {
            if (models != null) models.dispose();
        } finally {
            Gdx.app = previousApp;
            Gdx.files = previousFiles;
        }
    }

    @Test(timeout = 10000)
    public void duplicateGlbRequestsShareOneAssetUntilLastOwnerIsRemoved() throws Exception {
        List<RaptorModelCache.Asset> completed = new ArrayList<>();
        for (String id : new String[]{"first", "second"}) {
            models.loadAsync("car.glb", asset -> {
                completed.add(asset);
                if (asset != null) models.retain(id, asset);
            });
        }
        assertTrue(completed.isEmpty());
        while (completed.size() < 2 && !Thread.currentThread().isInterrupted()) models.update();
        RaptorModelCache.Asset original = completed.get(0);
        assertNotNull(original);
        assertNotNull(original.scene.scene);
        assertSame(original, completed.get(1));
        models.rename("second", "renamed");
        models.release("first");
        assertSame(original, models.load("assets://car.glb"));
        assertEquals(1, checks.get());
        models.release("renamed");
        RaptorModelCache.Asset fresh = models.load("car.glb");
        assertNotNull(fresh);
        assertNotSame(original, fresh);
        assertEquals(2, checks.get());
    }

    @Test(timeout = 10000)
    public void failedValidationAndSceneDisposalCompleteEachRequestOnce() {
        List<RaptorModelCache.Asset> completed = new ArrayList<>();
        models.loadAsync("missing.glb", completed::add);
        while (completed.isEmpty() && !Thread.currentThread().isInterrupted()) models.update();
        models.loadAsync("car.glb", completed::add);
        models.dispose();
        models = null;
        assertEquals(2, completed.size());
        assertNull(completed.get(0));
        assertNull(completed.get(1));
    }
}
