package org.catrobat.catroid.content;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.utils.viewport.ScreenViewport;

import org.catrobat.catroid.common.LookData;
import org.junit.After;
import org.junit.Before;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public abstract class LookRenderFixture {
	final Color batchColor = new Color(Color.WHITE);
	final ShaderProgram defaultShader = mock(ShaderProgram.class);
	ShaderProgram program = defaultShader;
	final List<ShaderProgram> programs = new ArrayList<>();
	final List<float[]> quads = new ArrayList<>();
	final List<Texture> textures = new ArrayList<>();
	final Texture texture = mock(Texture.class);
	final Stage stage = mock(Stage.class);
	final Stage uiStage = mock(Stage.class);
	final Group root = new Group();
	final Matrix4 transform = new Matrix4();
	final OrthographicCamera camera = new OrthographicCamera();
	final ScreenViewport viewport = new ScreenViewport(camera);
	boolean drawing;

	final SpriteBatch batch = mock(SpriteBatch.class, invocation -> {
		if (invocation.getMethod().getName().equals("draw")) {
			programs.add(program);
			Object[] args = invocation.getArguments();
			if (args[1] instanceof float[]) {
				textures.add((Texture) args[0]);
				int start = (int) args[2];
				quads.add(Arrays.copyOfRange((float[]) args[1], start, start + (int) args[3]));
			}
		}
		return org.mockito.Answers.RETURNS_DEFAULTS.answer(invocation);
	});

	@Before
	public void setUpRenderer() {
		root.setTransform(false);
		when(stage.getRoot()).thenReturn(root);
		when(stage.getBatch()).thenReturn(batch);
		when(uiStage.getBatch()).thenReturn(batch);
		when(texture.getWidth()).thenReturn(512);
		when(texture.getHeight()).thenReturn(256);
		when(texture.getMinFilter()).thenReturn(Texture.TextureFilter.Nearest);
		when(texture.getMagFilter()).thenReturn(Texture.TextureFilter.Nearest);
		camera.viewportWidth = 100;
		camera.viewportHeight = 100;
		viewport.setScreenBounds(0, 0, 100, 100);
		when(batch.getProjectionMatrix()).thenReturn(camera.combined);
		when(batch.getTransformMatrix()).thenReturn(transform);
		when(batch.isDrawing()).thenAnswer(call -> drawing);
		when(batch.isBlendingEnabled()).thenReturn(true);
		when(batch.getBlendSrcFunc()).thenReturn(GL20.GL_SRC_ALPHA);
		when(batch.getBlendSrcFuncAlpha()).thenReturn(GL20.GL_SRC_ALPHA);
		when(batch.getBlendDstFunc()).thenReturn(GL20.GL_ONE_MINUS_SRC_ALPHA);
		when(batch.getBlendDstFuncAlpha()).thenReturn(GL20.GL_ONE_MINUS_SRC_ALPHA);
		when(batch.getColor()).thenReturn(batchColor);
		when(batch.getPackedColor()).thenAnswer(call -> batchColor.toFloatBits());
		doAnswer(call -> {
			batchColor.set(call.getArgument(0), call.getArgument(1), call.getArgument(2), call.getArgument(3));
			return null;
		}).when(batch).setColor(anyFloat(), anyFloat(), anyFloat(), anyFloat());
		when(batch.getShader()).thenAnswer(call -> program);
		doAnswer(call -> {
			ShaderProgram shader = call.getArgument(0);
			program = shader == null ? defaultShader : shader;
			return null;
		}).when(batch).setShader(nullable(ShaderProgram.class));
	}

	@After
	public void tearDownRenderer() {
		Look.disposeSharedEffectShader();
	}

	Look addLook(LookData data, boolean clone) {
		Sprite sprite = new Sprite("fixture");
		sprite.isClone = clone;
		Look look = sprite.look;
		look.setLookData(data);
		look.setRenderingContext(null, null, uiStage);
		root.addActor(look);
		look.setStage(stage);
		return look;
	}

	LookData image(int width, int height, int... opaqueRects) {
		LookData data = new LookData("fixture");
		data.setPixmap(pixels(width, height, opaqueRects));
		data.setTextureRegion(new TextureRegion(texture, 12, 20, width, height));
		return data;
	}

	static Pixmap pixels(int width, int height, int... opaqueRects) {
		Pixmap pixmap = mock(Pixmap.class);
		when(pixmap.getWidth()).thenReturn(width);
		when(pixmap.getHeight()).thenReturn(height);
		when(pixmap.getFormat()).thenReturn(Pixmap.Format.Alpha);
		ByteBuffer pixels = ByteBuffer.allocate(width * height);
		for (int i = 0; i < opaqueRects.length; i += 4) {
			for (int y = opaqueRects[i + 1]; y < opaqueRects[i + 3]; y++) {
				for (int x = opaqueRects[i]; x < opaqueRects[i + 2]; x++) {
					pixels.put(y * width + x, (byte) 255);
				}
			}
		}
		when(pixmap.getPixels()).thenReturn(pixels);
		return pixmap;
	}
}
