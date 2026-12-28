package org.catrobat.catroid.raptor.render3;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.Disposable;

public class CinematicBloom implements Disposable {

    private static final int PASSES = 4;

    private final FrameBuffer[] downsampleFbos = new FrameBuffer[PASSES];
    private final FrameBuffer[] upsampleFbos = new FrameBuffer[PASSES];

    private ShaderProgram downsampleShader;
    private ShaderProgram upsampleShader;

    private final SpriteBatch batch;
    private final OrthographicCamera orthoCam;

    public float threshold = 0.85f;

    public CinematicBloom() {
        batch = new SpriteBatch();
        orthoCam = new OrthographicCamera();

        batch.disableBlending();

        String vsh = "attribute vec4 a_position;\n" +
                "attribute vec4 a_color;\n" +
                "attribute vec2 a_texCoord0;\n" +
                "uniform mat4 u_projTrans;\n" +
                "varying vec2 v_texCoords;\n" +
                "void main() {\n" +
                "    v_texCoords = a_texCoord0;\n" +
                "    gl_Position = u_projTrans * a_position;\n" +
                "}";

        downsampleShader = new ShaderProgram(vsh, Gdx.files.internal("shaders/bloom_downsample.frag").readString());
        upsampleShader = new ShaderProgram(vsh, Gdx.files.internal("shaders/bloom_upsample.frag").readString());

        if (!downsampleShader.isCompiled()) Gdx.app.error("Bloom", "Downsample error: " + downsampleShader.getLog());
        if (!upsampleShader.isCompiled()) Gdx.app.error("Bloom", "Upsample error: " + upsampleShader.getLog());
    }

    public void resize(int width, int height) {
        disposeFbos();

        int curW = width / 2;
        int curH = height / 2;

        for (int i = 0; i < PASSES; i++) {
            curW = Math.max(2, curW);
            curH = Math.max(2, curH);

            downsampleFbos[i] = new FrameBuffer(Pixmap.Format.RGBA8888, curW, curH, false);
            downsampleFbos[i].getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);

            if (i < PASSES - 1) {
                upsampleFbos[i] = new FrameBuffer(Pixmap.Format.RGBA8888, curW, curH, false);
                upsampleFbos[i].getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            }

            curW /= 2;
            curH /= 2;
        }

        orthoCam.setToOrtho(false, 1, 1);
    }

    public boolean isReady() {
        return downsampleShader.isCompiled() && upsampleShader.isCompiled();
    }

    public Texture process(Texture inputHdrScene) {
        batch.setProjectionMatrix(orthoCam.combined);

        Texture currentInput = inputHdrScene;

        for (int i = 0; i < PASSES; i++) {
            currentInput = filter(currentInput, downsampleFbos[i], downsampleShader, "u_threshold", i == 0 ? threshold : 0f);
        }

        for (int i = PASSES - 1; i > 0; i--) {
            currentInput = filter(currentInput, upsampleFbos[i - 1], upsampleShader, "u_sampleScale", 1f);
        }
        return currentInput;
    }

    private Texture filter(Texture source, FrameBuffer target, ShaderProgram shader, String parameter, float value) {
        target.begin();
        try {
            batch.setShader(shader);
            batch.begin();
            shader.setUniformf("u_texelSize", 1f / source.getWidth(), 1f / source.getHeight());
            shader.setUniformf(parameter, value);
            batch.draw(source, 0, 0, 1, 1, 0, 0, source.getWidth(), source.getHeight(), false, true);
        } finally {
            try {
                if (batch.isDrawing()) batch.end();
            } finally {
                target.end();
            }
        }
        return target.getColorBufferTexture();
    }

    private void disposeFbos() {
        for (int i = 0; i < PASSES; i++) {
            if (downsampleFbos[i] != null) downsampleFbos[i].dispose();
            if (upsampleFbos[i] != null) upsampleFbos[i].dispose();
        }
    }

    @Override
    public void dispose() {
        disposeFbos();
        if (downsampleShader != null) downsampleShader.dispose();
        if (upsampleShader != null) upsampleShader.dispose();
        batch.dispose();
    }
}
