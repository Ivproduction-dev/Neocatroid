package org.catrobat.catroid.neo3d.backend;

import android.content.Context;
import android.view.SurfaceView;

import org.catrobat.catroid.neo3d.Neo3DGameObject;
import org.catrobat.catroid.neo3d.Neo3DScene;
import org.catrobat.catroid.neo3d.Neo3DSkybox;

import java.util.Map;

public interface INeo3DBackend {

    String getName();

    default boolean isFilament() {
        return false;
    }

    default void attachSurfaceView(SurfaceView view) {
    }

    default void detachSurfaceView() {
    }

    boolean isAvailable();

    void initialize(Context context);

    boolean isInitialized();

    void loadScene(Neo3DScene scene);

    void unloadScene(String sceneId);

    void syncObject(String sceneId, Neo3DGameObject obj);

    default void syncObjectTransform(String sceneId, Neo3DGameObject obj) {
        syncObject(sceneId, obj);
    }

    void removeObject(String sceneId, String objectId);

    void loadModelBytes(String sceneId, String objectId, byte[] data, String sourceName);

    default void loadModelBytes(String sceneId, String objectId, byte[] data, String sourceName,
            Map<String, byte[]> resources) {
        loadModelBytes(sceneId, objectId, data, sourceName);
    }

    void applySkybox(String sceneId, Neo3DSkybox skybox);

    void tickAnimations(String sceneId, float deltaSec);

    void resize(int width, int height);

    void renderFrame(float deltaSec, long frameTimeNanos);

    void onResume();

    void onPause();

    BackendStats getStats();

    default float getLastFrameMs() {
        return getStats().lastFrameMs;
    }

    int getLoadedModelCount();

    void dispose();

    class BackendStats {
        public long framesRendered;
        public float lastFrameMs;
        public float avgFrameMs;
        public int liveScenes;
        public int liveObjects;
        public String detail = "";
    }
}
