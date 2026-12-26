package org.catrobat.catroid.content;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable;

import org.catrobat.catroid.common.LookData;
import org.junit.Before;
import org.junit.Test;
import org.mockito.InOrder;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class LookShaderBatchTest extends LookRenderFixture {
	private final Look.BrightnessContrastHueShader effect = mock(Look.BrightnessContrastHueShader.class);
	private LookData data;

	@Before
	public void setUpEffect() {
		Look.sharedShader = effect;
		when(effect.isCompiled()).thenReturn(true);
		data = image(8, 8, 0, 0, 8, 8);
	}

	@Test
	public void adjacentEffectsShareAProgramAndFlushBeforeChangingUniforms() {
		addEffect(50, 0);
		addEffect(50, 0);
		addEffect(50, 100);
		addEffect(125, 100);
		addLook(data, true);
		clearInvocations(batch);
		drawing = true;
		root.draw(batch, 1f);

		assertEquals(Arrays.asList(effect, effect, effect, effect, defaultShader), programs);
		assertSame(defaultShader, program);
		verify(batch).setShader(effect);
		verify(batch).setShader(null);
		verify(batch, times(2)).flush();
		verify(effect, times(3)).setUniformf("contrast", 1f);
		InOrder order = inOrder(batch, effect);
		order.verify(batch).setShader(effect);
		order.verify(effect).setUniformf("brightness", -0.5f);
		order.verify(effect).setUniformf("hue", 0f);
		order.verify(batch).flush();
		order.verify(effect).setUniformf("hue", 0.5f);
		order.verify(batch).flush();
		order.verify(effect).setUniformf("brightness", 0.25f);
		order.verify(batch).setShader(null);
	}

	@Test
	public void skippedLookDoesNotLeakEffectToNextActorOrNextPass() {
		addEffect(40, 5);
		addLook(data, true).drawOnlyInBuffer = true;
		root.addActor(new Actor() {
			@Override
			public void draw(Batch batch, float parentAlpha) {
				assertSame(defaultShader, batch.getShader());
			}
		});
		addEffect(40, 5);
		drawing = true;
		root.draw(batch, 1f);
		assertEquals(Arrays.asList(effect, effect), programs);
		assertSame(defaultShader, program);
		verify(batch, times(2)).setShader(effect);
		verify(batch, never()).flush();
	}

	@Test
	public void opaqueDuplicatesNeverSkipAnInterveningLayer() {
		addLook(data, true);
		addLook(data, true);
		root.addActor(new Actor() {
			@Override
			public void draw(Batch batch, float parentAlpha) {
				batch.draw(texture, 0f, 0f);
			}
		});
		addLook(data, true);
		drawing = true;
		root.draw(batch, 1f);
		assertEquals(3, programs.size());
		assertEquals(2, quads.size());
	}

	@Test
	public void restoresForeignProgramAndKeepsItsDrawsInLayerOrder() {
		ShaderProgram foreign = mock(ShaderProgram.class);
		addLook(data, true);
		addEffect(80, 10);
		addLook(data, true);
		addLook(data, true);
		program = foreign;
		drawing = true;
		root.draw(batch, 1f);
		assertEquals(Arrays.asList(foreign, effect, foreign, foreign), programs);
		assertSame(foreign, program);
		assertEquals(0, quads.size());
	}

	@Test
	public void restoresForeignProgramEvenIfDrawableThrows() {
		ShaderProgram foreign = mock(ShaderProgram.class);
		Look look = addEffect(80, 10);
		look.setDrawable(new BaseDrawable() {
			@Override
			public void draw(Batch batch, float x, float y, float width, float height) {
				assertSame(effect, batch.getShader());
				throw new IllegalStateException("failed draw");
			}
		});
		program = foreign;
		drawing = true;
		assertThrows(IllegalStateException.class, () -> look.draw(batch, 1f));
		assertSame(foreign, program);
	}

	@Test
	public void invalidationForcesUploadBeforeResumingAnEffectRun() {
		Look first = addEffect(125, 50);
		Look second = addEffect(125, 50);
		drawing = true;
		first.draw(batch, 1f);
		Look.invalidateEffectShaderUniforms();
		second.draw(batch, 1f);
		verify(batch).flush();
		verify(effect, times(2)).setUniformf("brightness", 0.25f);
		verify(effect, times(2)).setUniformf("hue", 0.25f);
		assertSame(defaultShader, program);
	}

	private Look addEffect(float brightness, float hue) {
		Look look = addLook(data, true);
		look.setBrightnessInUserInterfaceDimensionUnit(brightness);
		look.setColorInUserInterfaceDimensionUnit(hue);
		return look;
	}
}
