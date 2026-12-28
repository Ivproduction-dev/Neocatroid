package org.catrobat.catroid.raptor.postprocessing;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.crashinvaders.vfx.VfxRenderContext;
import com.crashinvaders.vfx.effects.ChainVfxEffect;
import com.crashinvaders.vfx.effects.ShaderVfxEffect;
import com.crashinvaders.vfx.framebuffer.VfxFrameBuffer;
import com.crashinvaders.vfx.framebuffer.VfxPingPongWrapper;

import java.util.Collections;
import java.util.Map;

public class CustomScreenShaderEffect extends ShaderVfxEffect implements ChainVfxEffect {

    private float time = 0f;
    private final ShaderUniforms locations;
    private Map<String, Object> uniforms = Collections.emptyMap();
    private Texture depthTexture;
    private Camera camera;

    public CustomScreenShaderEffect(String vertexCode, String fragmentCode) {
        super(new ShaderProgram(vertexCode, fragmentCode));
        if (!program.isCompiled()) {
            String log = program.getLog();
            program.dispose();
            throw new IllegalArgumentException(log);
        }
        locations = new ShaderUniforms(program);
    }

    public void setInputs(Map<String, Object> uniforms, Camera camera, Texture depthTexture) {
        this.uniforms = uniforms;
        this.camera = camera;
        this.depthTexture = depthTexture;
    }

    @Override
    public void update(float delta) {
        super.update(delta);
        time += delta;
    }

    @Override
    public void rebind() {
        super.rebind();
        if (program.isCompiled()) {
            program.bind();
            program.setUniformi(locations.location("u_texture0"), 0);
        }
    }

    @Override
    public void render(VfxRenderContext context, VfxPingPongWrapper buffers) {
        VfxFrameBuffer src = buffers.getSrcBuffer();
        VfxFrameBuffer dst = buffers.getDstBuffer();

        program.bind();
        if (depthTexture != null && camera != null) {
            depthTexture.bind(1);
            program.setUniformi(locations.location("u_depthTexture"), 1);
            program.setUniformf(locations.location("u_cameraNear"), camera.near);
            program.setUniformf(locations.location("u_cameraFar"), camera.far);
        } else {
            program.setUniformi(locations.location("u_depthTexture"), 0);
        }
        src.getTexture().bind(0);
        program.setUniformi(locations.location("u_texture0"), 0);
        program.setUniformf(locations.location("u_time"), time);
        locations.apply(uniforms);

        renderShader(context, dst);
    }
}
