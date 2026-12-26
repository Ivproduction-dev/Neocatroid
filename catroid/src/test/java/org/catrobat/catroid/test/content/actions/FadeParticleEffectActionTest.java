package org.catrobat.catroid.test.content.actions;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.ParticleEffect;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter;
import com.badlogic.gdx.math.Vector2;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.content.Look;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.actions.FadeParticleEffectAction;
import org.catrobat.catroid.particles.ParticleManager;
import org.catrobat.catroid.physics.IPhysicsWorld;
import org.catrobat.catroid.test.StaticSingletonInitializer;
import org.catrobat.catroid.test.particles.ParticleGraphics;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class FadeParticleEffectActionTest {
	@Rule
	public final ParticleGraphics graphics = new ParticleGraphics();
	private Scene previousScene;

	@Before
	public void setUp() {
		StaticSingletonInitializer.initializeStaticSingletonMethods();
		previousScene = ProjectManager.getInstance().getCurrentlyPlayingScene();
		Scene scene = mock(Scene.class);
		IPhysicsWorld world = mock(IPhysicsWorld.class);
		when(scene.getPhysicsWorld()).thenReturn(world);
		when(world.getGravity()).thenReturn(new Vector2(0f, -10f));
		ProjectManager.getInstance().setCurrentlyPlayingScene(scene);
	}

	@After
	public void tearDown() {
		ProjectManager.getInstance().setCurrentlyPlayingScene(previousScene);
	}

	@Test
	public void fadeInInitializesParticleEffectForLookDraw() throws Exception {
		Sprite sprite = new Sprite("particleSprite");
		FadeParticleEffectAction action = new FadeParticleEffectAction();
		action.setSprite(sprite);
		action.setFadeIn(true);

		action.act(0f);

		Field particleEffectField = sprite.look.getClass().getDeclaredField("particleEffect");
		particleEffectField.setAccessible(true);
		assertNotNull((ParticleEffect) particleEffectField.get(sprite.look));
	}

	@Test
	public void eachLookUpdatesOnceButDrawsToEveryTargetIncludingDuringFadeOut() throws Exception {
		Look first = new Sprite("first").look;
		Look second = new Sprite("second").look;
		first.hasParticleEffect = second.hasParticleEffect = true;
		ParticleEffect effect = spy(first.getParticleEffect());
		Field field = Look.class.getDeclaredField("particleEffect");
		field.setAccessible(true);
		field.set(first, effect);
		Batch target = mock(Batch.class);
		Batch screen = mock(Batch.class);

		first.draw(target, 1f);
		first.draw(target, 1f);
		first.draw(screen, 1f);
		second.draw(screen, 1f);
		verify(effect).update(0.016f);
		verify(effect, times(2)).draw(target);
		verify(effect).draw(screen);
		assertTrue(second.getParticleEmitter().getActiveCount() > 0);

		Look.tickGlobalFrame();
		first.hasParticleEffect = false;
		first.draw(target, 1f);
		first.draw(screen, 1f);
		verify(effect, times(2)).update(0.016f);
		verify(effect, times(3)).draw(target);
		verify(effect, times(2)).draw(screen);
		assertFalse(first.getParticleEmitter().isContinuous());

		Look.tickGlobalFrame();
		first.pauseParticleEffect();
		first.draw(target, 1f);
		verify(effect, times(2)).update(0.016f);
		verify(effect, times(4)).draw(target);
		first.resumeParticleEffect();
		first.draw(screen, 1f);
		verify(effect, times(3)).update(0.016f);
	}

	@Test
	public void looksShareOnlyTheTextureAndClearingOneDoesNotDisposeIt() {
		Look first = new Sprite("first").look;
		Look second = new Sprite("second").look;
		ParticleEmitter left = first.getParticleEmitter();
		ParticleEmitter right = second.getParticleEmitter();
		Texture texture = left.getSprites().first().getTexture();
		assertSame(texture, right.getSprites().first().getTexture());
		verify(Gdx.gl).glGenTexture();
		assertNotSame(left, right);
		assertNotSame(left.getSprites().first(), right.getSprites().first());
		left.getTint().getColors()[0] = 0.25f;
		assertEquals(1f, right.getTint().getColors()[0], 0f);
		first.hasParticleEffect = true;
		Batch batch = mock(Batch.class);
		first.draw(batch, 1f);
		first.clearParticleEffect();
		assertTrue(texture.getTextureObjectHandle() != 0);
		first.draw(batch, 1f);
		assertTrue(first.getParticleEmitter().getActiveCount() > 0);
		assertEquals(0, right.getActiveCount());
		ParticleManager.getInstance().dispose();
		assertEquals(0, texture.getTextureObjectHandle());
	}
}
