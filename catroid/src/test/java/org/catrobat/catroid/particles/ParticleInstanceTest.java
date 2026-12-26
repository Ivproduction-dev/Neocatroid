package org.catrobat.catroid.particles;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

public class ParticleInstanceTest {
	private final ParticleEffectModel model = new ParticleEffectModel();
	private final ParticleInstance.ParticlePool pool = new ParticleInstance.ParticlePool();
	private final TextureRegion region = new TextureRegion();
	private final Batch batch = mock(Batch.class);
	private final List<Integer> centers = new ArrayList<>();

	@Before
	public void setUp() {
		model.emissionRate = 0f;
		model.lifetimeVariance = 0f;
		model.mode = ParticleEffectModel.EmitterMode.RADIUS;
		model.angle = model.angleVariance = 0f;
		model.rotatePerSecond = model.rotatePerSecondVariance = 0f;
		model.startRadiusVariance = model.endRadiusVariance = 0f;
		model.startA = model.endA = 1f;
		model.alphaCurve = new ParticleCurve();

		region.setTexture(mock(Texture.class));
		doAnswer(call -> {
			// Opposite vertices give the center regardless of randomized size and spin.
			float[] vertices = call.getArgument(1);
			centers.add(Math.round((vertices[0] + vertices[10]) / 2f));
			return null;
		}).when(batch).draw(same(region.getTexture()), any(float[].class), eq(0), eq(20));
	}

	@Test
	public void fillsLowestFreeSlotsAndPreservesDrawOrderAcrossGaps() {
		ParticleInstance effect = new ParticleInstance("ordered", model, region, pool);
		for (int i = 1; i <= 7; i++) {
			model.lifetime = i % 2 == 0 ? 0.25f : 2f;
			model.startRadius = model.endRadius = i;
			effect.burst(1);
		}
		effect.update(0.25f);
		assertCenters(effect, 1, 3, 5, 7);
		assertEquals(3, pool.getFree());

		model.startRadius = model.endRadius = 8f;
		effect.burst(2);
		assertEquals(1, pool.getFree());
		effect.update(0f);
		assertCenters(effect, 1, 8, 3, 8, 5, 7);

		model.startRadius = model.endRadius = 9f;
		effect.burst(2);
		effect.update(0f);
		assertCenters(effect, 1, 8, 3, 8, 5, 9, 7, 9);

		effect.update(1.75f);
		assertCenters(effect, 8, 8, 9, 9);
		model.startRadius = model.endRadius = 10f;
		effect.burst(1);
		effect.update(0f);
		assertCenters(effect, 10, 8, 8, 9, 9);
	}

	@Test
	public void limitsBurstsPerEmitterAndReusesParticlesWithoutDrawingOldState() {
		model.maxParticles = 301;
		ParticleInstance first = new ParticleInstance("first", model, region, pool);
		first.burst(600);
		first.burst(1);
		first.update(0f);
		first.draw(batch);
		assertEquals(300, centers.size());
		first.stop(true);
		assertCenters(first);
		assertEquals(300, pool.getFree());

		model.maxParticles = 0;
		model.mode = ParticleEffectModel.EmitterMode.GRAVITY;
		model.posVarX = model.posVarY = 0f;
		ParticleInstance second = new ParticleInstance("second", model, region, pool);
		second.burst(2);
		assertEquals(299, pool.getFree());
		assertCenters(second);
		second.update(0f);
		assertCenters(second, 0);
		second.reset();
		assertCenters(second);
		assertEquals(300, pool.getFree());
	}

	@Test
	public void emitsBeforeAgingAndKeepsUnusedTimeWhenFull() {
		model.maxParticles = 1;
		model.emissionRate = 4f;
		model.lifetime = 0.5f;
		model.startRadius = model.endRadius = 6f;
		ParticleInstance effect = new ParticleInstance("continuous", model, region, pool);
		effect.update(0.25f);
		assertCenters(effect, 6);
		effect.update(0.25f);
		assertCenters(effect);
		effect.update(0f);
		assertCenters(effect, 6);

		effect.stop(false);
		effect.update(0.25f);
		assertCenters(effect, 6);
		effect.update(0.25f);
		effect.update(0.25f);
		assertCenters(effect);
		effect.reset();
		effect.update(0.25f);
		assertCenters(effect, 6);
	}

	private void assertCenters(ParticleInstance effect, Integer... expected) {
		centers.clear();
		effect.draw(batch);
		assertEquals(Arrays.asList(expected), centers);
	}
}
