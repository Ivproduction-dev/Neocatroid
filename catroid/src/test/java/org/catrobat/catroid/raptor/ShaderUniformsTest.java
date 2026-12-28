package org.catrobat.catroid.raptor;

import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import org.catrobat.catroid.raptor.postprocessing.ShaderUniforms;
import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class ShaderUniformsTest {
    @Test
    public void activeAndMissingLocationsAreCachedUntilRelink() {
        ShaderProgram shader = mock(ShaderProgram.class);
        when(shader.getHandle()).thenReturn(10);
        when(shader.fetchUniformLocation("u_bias", false)).thenReturn(4, 7);
        when(shader.fetchUniformLocation("u_missing", false)).thenReturn(-1);
        ShaderUniforms uniforms = new ShaderUniforms(shader);
        uniforms.apply(Collections.singletonMap("u_bias", 0.25f));
        uniforms.apply(Collections.singletonMap("u_bias", 0.5f));
        verify(shader).fetchUniformLocation("u_bias", false);
        verify(shader).setUniformf(4, 0.25f);
        verify(shader).setUniformf(4, 0.5f);
        assertEquals(-1, uniforms.location("u_missing"));
        assertEquals(-1, uniforms.location("u_missing"));
        verify(shader).fetchUniformLocation("u_missing", false);
        when(shader.getHandle()).thenReturn(11);
        assertEquals(7, uniforms.location("u_bias"));
        verify(shader, times(2)).fetchUniformLocation("u_bias", false);
    }

    @Test
    public void changingEnabledEffectsUpdatesDepthRequirement() {
        PostProcessingComponent config = new PostProcessingComponent();
        assertFalse(BufferPipeline.usesDepth(config));
        PostProcessingData.SSGI gi = new PostProcessingData.SSGI();
        config.effects.add(gi);
        assertTrue(BufferPipeline.usesDepth(config));
        gi.isEnabled = false;
        assertFalse(BufferPipeline.usesDepth(config));
        config.effects.add(new PostProcessingData.HeightFog());
        assertTrue(BufferPipeline.usesDepth(config));
        config.isActive = false;
        assertFalse(BufferPipeline.usesDepth(config));
    }
}
