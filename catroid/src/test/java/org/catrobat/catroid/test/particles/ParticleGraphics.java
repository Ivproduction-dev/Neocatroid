package org.catrobat.catroid.test.particles;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.utils.GdxNativesLoader;

import org.catrobat.catroid.particles.ParticleManager;
import org.junit.rules.ExternalResource;

import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public final class ParticleGraphics extends ExternalResource {
	private final Application app = Gdx.app;
	private final Graphics graphics = Gdx.graphics;
	private final Files files = Gdx.files;
	private final GL20 gl = Gdx.gl;
	private final GL20 gl20 = Gdx.gl20;

	@Override
	protected void before() {
		GdxNativesLoader.load();
		Gdx.app = mock(Application.class);
		Gdx.graphics = mock(Graphics.class);
		Gdx.files = mock(Files.class);
		Gdx.gl = Gdx.gl20 = mock(GL20.class);
		AtomicInteger handles = new AtomicInteger();
		when(Gdx.gl.glGenTexture()).thenAnswer(call -> handles.incrementAndGet());
		when(Gdx.graphics.getDeltaTime()).thenReturn(0.016f);
		FileHandle assets = new FileHandle("src/main/assets");
		when(Gdx.files.internal(anyString())).thenAnswer(call -> assets.child(call.getArgument(0)));
		when(Gdx.files.absolute(anyString())).thenAnswer(call -> new FileHandle(call.<String>getArgument(0)));
	}

	@Override
	protected void after() {
		try {
			ParticleManager.getInstance().dispose();
		} finally {
			Texture.clearAllTextures(Gdx.app);
			Gdx.app = app;
			Gdx.graphics = graphics;
			Gdx.files = files;
			Gdx.gl = gl;
			Gdx.gl20 = gl20;
		}
	}
}
