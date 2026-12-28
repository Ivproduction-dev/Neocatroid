package org.catrobat.catroid.raptor.postprocessing;

import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.shaders.DefaultShader;

public class CustomObjectShader extends DefaultShader {
    private final CustomShaderAttribute attribute;
    private final ShaderUniforms uniforms;

    public CustomObjectShader(Renderable renderable, CustomShaderAttribute attribute) {
        super(renderable, new DefaultShader.Config(), attribute.program);
        this.attribute = attribute;
        uniforms = new ShaderUniforms(attribute.program);
    }

    @Override
    public boolean canRender(Renderable renderable) {
        CustomShaderAttribute current = (CustomShaderAttribute) renderable.material.get(CustomShaderAttribute.Type);
        return current != null && current.program == attribute.program && super.canRender(renderable);
    }

    @Override
    public void render(Renderable renderable) {
        CustomShaderAttribute current = attribute;
        if (renderable.material.has(CustomShaderAttribute.Type)) {
            current = (CustomShaderAttribute) renderable.material.get(CustomShaderAttribute.Type);
        }

        int uTimeLoc = uniforms.location("u_time");
        if (uTimeLoc != -1) {
            float time = (float) ((System.currentTimeMillis() % 100000) / 1000.0);
            program.setUniformf(uTimeLoc, time);
        }

        int uCamLoc = uniforms.location("u_customCameraPosition");
        if (uCamLoc != -1 && camera != null) {
            program.setUniformf(uCamLoc, camera.position.x, camera.position.y, camera.position.z);
        }

        uniforms.apply(current.uniforms);
        super.render(renderable);
    }
}
