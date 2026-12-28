package org.catrobat.catroid.raptor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.RenderableProvider;
import com.badlogic.gdx.graphics.g3d.utils.ShaderProvider;

import net.mgsx.gltf.scene3d.scene.Scene;

import java.util.ArrayList;
import java.util.function.Consumer;

final class SceneModelBatch extends ModelBatch {
    private final Consumer<ModelInstance> discard;
    private final ArrayList<ModelInstance> failed = new ArrayList<>();

    SceneModelBatch(ShaderProvider shaders) {
        super(shaders);
        discard = null;
    }

    SceneModelBatch(ModelBatch source, Consumer<ModelInstance> discard) {
        super(source.getShaderProvider(), source.getRenderableSorter());
        this.discard = discard;
    }

    @Override
    public <T extends RenderableProvider> void render(Iterable<T> providers, Environment environment) {
        for (T provider : providers) {
            try {
                submit(provider, environment);
            } catch (RuntimeException | Error failure) {
                if (discard == null || !(provider instanceof Scene)) throw failure;
                failed.add(((Scene) provider).modelInstance);
                Gdx.app.error("3DManager", "PBR object render failed", failure);
            }
        }
    }

    void submit(RenderableProvider provider, Environment environment) {
        int start = renderables.size;
        try {
            if (environment == null) {
                render(provider);
            } else {
                render(provider, environment);
            }
        } catch (RuntimeException | Error failure) {
            renderables.truncate(start);
            throw failure;
        }
    }

    @Override
    public void end() {
        try {
            super.end();
        } finally {
            releasePending();
        }
    }

    void releasePending() {
        if (camera != null) {
            camera = null;
            renderables.clear();
            renderablesPool.flush();
            context.end();
        }
        if (!failed.isEmpty()) {
            try {
                failed.forEach(discard);
            } finally {
                failed.clear();
            }
        }
    }
}
