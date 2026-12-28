package org.catrobat.catroid.raptor.postprocessing;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.crashinvaders.vfx.VfxRenderContext;
import com.crashinvaders.vfx.effects.ChainVfxEffect;
import com.crashinvaders.vfx.effects.ShaderVfxEffect;
import com.crashinvaders.vfx.framebuffer.VfxFrameBuffer;
import com.crashinvaders.vfx.framebuffer.VfxPingPongWrapper;

public class SsgiEffect extends ShaderVfxEffect implements ChainVfxEffect {

    private static final String VSH = "attribute vec4 a_position;\n" +
            "attribute vec2 a_texCoord0;\n" +
            "varying vec2 v_texCoords;\n" +
            "void main() {\n" +
            "    v_texCoords = a_texCoord0;\n" +
            "    gl_Position = a_position;\n" +
            "}";

    private static final String FSH = Gdx.files.internal("shaders/ssgi.frag").readString();

    private Texture depthTexture;
    private Camera camera;

    private float radius = 1.0f;
    private float intensity = 1.0f;
    private float bias = 0.05f;
    private float ssaoStrength = 1.0f;
    private final Color baseAlbedo = new Color(0.1f, 0.1f, 0.1f, 1.0f);

    private float flipDepth = 1.0f;

    public SsgiEffect() {
        super(new ShaderProgram(VSH, FSH));
        if (!program.isCompiled()) {
            Gdx.app.error("SsgiEffect", "Shader compilation error:\n" + program.getLog());
        }
    }

    public void setCamera(Camera camera) { this.camera = camera; }
    public void setDepthTexture(Texture depthTexture) { this.depthTexture = depthTexture; }

    public void setParams(float radius, float intensity, float bias, float ssaoStrength, Color baseAlbedo, boolean flipDepth) {
        this.radius = radius;
        this.intensity = intensity;
        this.bias = bias;
        this.ssaoStrength = ssaoStrength;
        this.baseAlbedo.set(baseAlbedo);
        this.flipDepth = flipDepth ? 1.0f : 0.0f;
    }

    public void setParams(float radius, float intensity, float bias) {
        this.radius = radius;
        this.intensity = intensity;
        this.bias = bias;
    }

    @Override
    public void render(VfxRenderContext context, VfxPingPongWrapper buffers) {
        VfxFrameBuffer src = buffers.getSrcBuffer();
        program.bind();
        if (depthTexture != null) depthTexture.bind(1);
        src.getTexture().bind(0);
        program.setUniformi("u_texture0", 0);
        program.setUniformi("u_depthTexture", 1);
        if (camera != null) {
            program.setUniformMatrix("u_projectionMatrix", camera.projection);
            program.setUniformMatrix("u_viewMatrix", camera.view);
            program.setUniformf("u_farPlane", camera.far);
        }
        program.setUniformf("u_radius", radius);
        program.setUniformf("u_intensity", intensity);
        if (program.hasUniform("u_bias")) program.setUniformf("u_bias", bias);
        if (program.hasUniform("u_ssaoStrength")) program.setUniformf("u_ssaoStrength", ssaoStrength);
        if (program.hasUniform("u_baseAlbedo")) program.setUniformf("u_baseAlbedo", baseAlbedo.r, baseAlbedo.g, baseAlbedo.b);
        if (program.hasUniform("u_flipDepth")) program.setUniformf("u_flipDepth", flipDepth);
        renderShader(context, buffers.getDstBuffer());
    }
}
