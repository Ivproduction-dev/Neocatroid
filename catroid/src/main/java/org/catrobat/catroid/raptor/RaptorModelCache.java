package org.catrobat.catroid.raptor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.AssetManager;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.loader.ObjLoader;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.async.AsyncExecutor;
import com.badlogic.gdx.utils.async.AsyncResult;

import net.mgsx.gltf.loaders.glb.GLBAssetLoader;
import net.mgsx.gltf.loaders.gltf.GLTFAssetLoader;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

import org.catrobat.catroid.utils.ModelPathProcessor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

final class RaptorModelCache implements Disposable {
    static final class Asset {
        final String path;
        final SceneAsset scene;
        final Model model;
        private int references;

        Asset(String path, SceneAsset scene, Model model) {
            this.path = path;
            this.scene = scene;
            this.model = model;
        }
    }

    private static final class Pending {
        final List<Consumer<Asset>> requests = new ArrayList<>();
        final AsyncResult<Boolean> validation;
        boolean queued;

        Pending(AsyncResult<Boolean> validation) {
            this.validation = validation;
        }
    }

    private final Map<String, Asset> loaded = new HashMap<>();
    private final Map<String, Asset> owners = new HashMap<>();
    private final Map<String, Pending> pending = new LinkedHashMap<>();
    private final Predicate<FileHandle> preflight;
    private final AsyncExecutor validator = new AsyncExecutor(1);
    private final FileHandleResolver resolver = path -> path.startsWith("/")
            ? Gdx.files.absolute(path) : Gdx.files.internal(path);
    private final AssetManager assets = new AssetManager(resolver);

    RaptorModelCache(Predicate<FileHandle> preflight) {
        this.preflight = preflight;
        assets.setLoader(Model.class, new ObjLoader(resolver));
        assets.setErrorListener((descriptor, error) -> Gdx.app.error("3DManager", "Cannot load " + descriptor.fileName, error));
    }

    static String pathOf(String name) {
        if (name.startsWith("assets://")) name = name.substring("assets://".length());
        return name.startsWith("/") ? name : "models/" + name;
    }

    private static boolean isScene(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".glb") || lower.endsWith(".gltf");
    }

    private void enqueue(String path) {
        if (isScene(path)) {
            String suffix = path.substring(path.lastIndexOf('.'));
            if (assets.getLoader(SceneAsset.class, path) == null) {
                if (suffix.equalsIgnoreCase(".glb")) {
                    assets.setLoader(SceneAsset.class, suffix, new GLBAssetLoader(resolver));
                } else {
                    assets.setLoader(SceneAsset.class, suffix, new GLTFAssetLoader(resolver));
                }
            }
            assets.load(path, SceneAsset.class);
        } else {
            assets.load(path, Model.class);
        }
    }

    private Asset remember(String path) {
        Asset asset = isScene(path) ? new Asset(path, assets.get(path, SceneAsset.class), null)
                : new Asset(path, null, assets.get(path, Model.class));
        loaded.put(path, asset);
        return asset;
    }

    Asset load(String name) throws IOException {
        String path = pathOf(name);
        Asset existing = loaded.get(path);
        if (existing != null) return existing;
        FileHandle file = resolver.resolve(path);
        if (!assets.contains(path)) {
            if (!preflight.test(file)) return null;
            if (!isScene(path)) {
                FileHandle patched = ModelPathProcessor.process(file);
                Model model = new ObjLoader(f -> patched.parent().child(f)).loadModel(patched, true);
                if (model == null) return null;
                Asset asset = new Asset(path, null, model);
                loaded.put(path, asset);
                return asset;
            }
            enqueue(path);
        }
        while (!assets.isLoaded(path) && !assets.update()) {
            if (!assets.contains(path) && assets.isFinished()) return null;
        }
        return assets.isLoaded(path) ? remember(path) : null;
    }

    void loadAsync(String name, Consumer<Asset> request) {
        String path = pathOf(name);
        Asset existing = loaded.get(path);
        if (existing != null) {
            request.accept(existing);
            return;
        }
        Pending batch = pending.computeIfAbsent(path, key -> new Pending(
                validator.submit(() -> preflight.test(resolver.resolve(key)))));
        batch.requests.add(request);
    }

    void update() {
        if (pending.isEmpty()) return;
        if (!assets.isFinished()) assets.update(5);
        Iterator<Map.Entry<String, Pending>> iterator = pending.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Pending> entry = iterator.next();
            String path = entry.getKey();
            Pending batch = entry.getValue();
            Asset asset = loaded.get(path);
            try {
                if (asset == null && !batch.queued) {
                    if (!batch.validation.isDone()) continue;
                    if (Boolean.TRUE.equals(batch.validation.get())) {
                        enqueue(path);
                        batch.queued = true;
                        continue;
                    }
                } else if (asset == null) {
                    if (assets.isLoaded(path)) asset = remember(path);
                    else if (!assets.isFinished()) continue;
                }
            } catch (Throwable error) {
                Gdx.app.error("3DManager", "Cannot load " + path, error);
            }
            iterator.remove();
            for (Consumer<Asset> request : batch.requests) request.accept(asset);
            discardUnused(asset);
        }
    }

    void retain(String id, Asset asset) {
        asset.references++;
        Asset previous = owners.put(id, asset);
        if (previous != null) release(previous);
    }

    void rename(String oldId, String newId) {
        Asset asset = owners.remove(oldId);
        if (asset != null) owners.put(newId, asset);
    }

    void release(String id) {
        Asset asset = owners.remove(id);
        if (asset != null) release(asset);
    }

    private void release(Asset asset) {
        asset.references--;
        discardUnused(asset);
    }

    void discardUnused(Asset asset) {
        if (asset == null || asset.references != 0 || pending.containsKey(asset.path)) return;
        if (!loaded.remove(asset.path, asset)) return;
        if (assets.isLoaded(asset.path)) assets.unload(asset.path);
        else asset.model.dispose();
    }

    @Override
    public void dispose() {
        for (Pending batch : pending.values()) {
            for (Consumer<Asset> request : batch.requests) request.accept(null);
        }
        pending.clear();
        validator.dispose();
        for (Asset asset : loaded.values()) {
            if (!assets.isLoaded(asset.path)) asset.model.dispose();
        }
        loaded.clear();
        owners.clear();
        assets.dispose();
    }
}
