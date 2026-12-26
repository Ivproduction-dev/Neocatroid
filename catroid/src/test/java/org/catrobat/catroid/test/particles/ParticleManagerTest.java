package org.catrobat.catroid.test.particles;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.content.EasingFunctions;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.particles.ParticleCurve;
import org.catrobat.catroid.particles.ParticleEffectModel;
import org.catrobat.catroid.particles.ParticleInstance;
import org.catrobat.catroid.particles.ParticleManager;
import org.catrobat.catroid.test.StaticSingletonInitializer;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class ParticleManagerTest {
	@Rule
	public final ParticleGraphics graphics = new ParticleGraphics();
	private final ParticleEffectModel template = new ParticleEffectModel();
	private ParticleManager manager;

	@Before
	public void setUp() {
		manager = ParticleManager.getInstance();
		manager.registerEffectTemplate("fire.particle", template);
	}

	@Test
	public void defaultTextureIsLazySharedAndReloadsInPlaceAfterContextLoss() {
		verify(Gdx.gl, never()).glGenTexture();
		manager.spawnInstance("fire.particle", "left", 1f, 2f);
		TextureRegion region = manager.getTextureRegionForModel(template);
		Texture texture = region.getTexture();
		int handle = texture.getTextureObjectHandle();
		manager.spawnInstance("fire.particle", "right", 3f, 4f);
		manager.updateAll(0.01f);
		manager.validateGLContext();
		assertSame(region, manager.getTextureRegionForModel(template));
		verify(Gdx.gl).glGenTexture();
		assertTrue(texture.isManaged());

		Texture.invalidateAllTextures(Gdx.app);
		assertSame(region, manager.getTextureRegionForModel(template));
		assertNotEquals(handle, texture.getTextureObjectHandle());
		manager.dispose();
		assertEquals(0, texture.getTextureObjectHandle());
		assertNotSame(region, manager.getTextureRegionForModel(template));
	}

	@Test
	public void projectTextureIsSharedUntilSceneReset() {
		StaticSingletonInitializer.initializeStaticSingletonMethods();
		Project project = mock(Project.class);
		File texture = Gdx.files.internal("particle.png").file();
		when(project.getFile("particle.png")).thenReturn(texture);
		ProjectManager.getInstance().withBrickPreview(project, null, null, () -> {
			TextureRegion fallback = manager.getTextureRegionForModel(template);
			template.textureFileName = "\t'particle.png'";
			TextureRegion custom = manager.getTextureRegionForModel(template);
			assertNotSame(fallback, custom);
			template.textureFileName = "particle.png";
			assertSame(custom, manager.getTextureRegionForModel(template));
			verify(project).getFile("particle.png");
			manager.resetForNewScene();
			assertEquals(0, custom.getTexture().getTextureObjectHandle());
			assertSame(fallback, manager.getTextureRegionForModel(null));
		});
	}

	@Test
	public void spawnedModelsHaveIndependentParametersCurvesAndKeyframes() {
		template.sizeCurve.addKeyframe(new ParticleCurve.Keyframe(0.5f, 11f, 2f, EasingFunctions.EasingType.SINE_IN));
		// Serializing a non-finite value used to make the copy fall back to the original template.
		template.fadeInTime = Float.NaN;
		template.speed = 42f;
		manager.spawnInstance("fire.particle", "a", 0f, 0f);
		manager.spawnInstance("fire.particle", "b", 0f, 0f);
		ParticleEffectModel first = manager.getInstance("a").model;
		ParticleEffectModel second = manager.getInstance("b").model;
		first.speed = 7f;
		first.sizeCurve.getKeyframes().get(1).value = 100f;
		first.spinCurve.getKeyframes().clear();
		first.alphaCurve.getKeyframes().get(0).value = 0f;
		for (ParticleEffectModel other : new ParticleEffectModel[] {template, second}) {
			assertEquals(42f, other.speed, 0f);
			ParticleCurve.Keyframe key = other.sizeCurve.getKeyframes().get(1);
			assertEquals(11f, key.value, 0f);
			assertEquals(2f, key.variance, 0f);
			assertSame(EasingFunctions.EasingType.SINE_IN, key.easingType);
			assertEquals(2, other.spinCurve.getKeyframes().size());
			assertEquals(1f, other.alphaCurve.getKeyframes().get(0).value, 0f);
		}
	}

	@Test
	public void replacingAnIdStopsTheOldEmitterAndImmediateStopRemovesTheNewOne() {
		manager.spawnInstance("fire.particle", "a", 0f, 0f);
		ParticleInstance first = manager.getInstance("a");
		first.burst(1);
		first.update(0f);
		manager.spawnInstance("fire.particle", "'a'", 10f, 20f);
		ParticleInstance replacement = manager.getInstance("a");
		assertNotSame(first, replacement);
		assertEquals(10f, replacement.x, 0f);
		Batch batch = mock(Batch.class);
		first.draw(batch);
		verifyNoInteractions(batch);
		manager.stopInstance("a", false);
		assertSame(replacement, manager.getInstance("a"));
		manager.stopInstance("a", true);
		assertNull(manager.getInstance("a"));
	}

	@Test
	public void queuedActorCannotReturnAfterSceneReset() {
		manager.spawnInstance("fire.particle", "pending", 0f, 0f);
		ArgumentCaptor<Runnable> addActor = ArgumentCaptor.forClass(Runnable.class);
		verify(Gdx.app).postRunnable(addActor.capture());
		manager.resetForNewScene();
		addActor.getValue().run();
		manager.bringToFront("pending");
		verify(Gdx.app).postRunnable(any(Runnable.class));
		assertNull(manager.getInstance("pending"));
	}
}
