package org.catrobat.catroid.content;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Scaling;

import org.catrobat.catroid.common.LookData;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class LookGeometryTest extends LookRenderFixture {
	@Test
	public void cameraAndSpansReadOneTransformPerDraw() {
		Look look = spy(addLook(image(128, 128, 0, 0, 8, 8, 120, 120, 128, 128), false));
		look.setRenderingContext(camera, viewport, uiStage);
		look.setPosition(4f, -118f);
		org.mockito.Mockito.clearInvocations(look);
		drawing = true;
		look.draw(batch, 1f);
		assertEquals(1, quads.size());
		verify(look).validate();
		verify(look).getX();
		verify(look).getY();
		verify(look).getRotation();
		verify(look).getScaleX();
		verify(look).getScaleY();
		verify(look).getOriginX();
		verify(look).getOriginY();
		verify(look).getImageWidth();
		verify(look).getImageHeight();
	}

	@Test
	public void cameraIncludesMirroredEdgeAndAllFourRotatedOrDeformedCorners() {
		Look look = addLook(image(16, 8, 0, 0, 16, 8), true);
		look.setRenderingContext(camera, viewport, uiStage);
		look.setOrigin(4f, 2f);
		look.setScale(-2f, -2f);
		drawing = true;
		look.setPosition(72f, 0f); // left edge is at 52, including the two-pixel margin
		look.draw(batch, 1f);
		assertEquals(1, quads.size());
		look.setX(72.125f);
		look.draw(batch, 1f);
		assertEquals(1, quads.size());

		look.setOrigin(0f, 0f);
		look.setScale(1f);
		look.setPosition(55f, 0f);
		look.setRotation(45f);
		look.draw(batch, 1f);
		assertEquals(2, quads.size());
		look.setRotation(0f);
		look.setPosition(60f, 0f);
		look.setCornerOffsets(0f, 8f, -28f, 8f, 0f, 0f, 0f, 0f);
		look.draw(batch, 1f);
		assertEquals(3, quads.size());
	}

	@Test
	public void sparseImageClipsEachSpanAndDoesNotChangeBatchColorWhenAllAreOutside() {
		LookData data = image(128, 128, 0, 0, 8, 8, 120, 120, 128, 128);
		Look look = addLook(data, true);
		look.setRenderingContext(camera, viewport, uiStage);
		look.setPosition(4f, -118f);
		drawing = true;
		look.draw(batch, 1f);
		assertEquals(1, quads.size());
		assertEquals(20, quads.get(0).length);
		assertEquals(4f, quads.get(0)[0], 0f);
		assertEquals(2f, quads.get(0)[1], 0f);

		batchColor.set(Color.RED);
		look.setPosition(-64f, -64f);
		look.draw(batch, 1f);
		assertEquals(1, quads.size());
		assertEquals(Color.RED, batchColor);
		transform.setToTranslation(100f, 0f, 0f);
		look.draw(batch, 1f);
		assertEquals(40, quads.get(1).length);
		assertSpans(look, quads.get(1));
	}

	@Test
	public void spansTrackTransformTintImageLayoutAtlasAndReplacementMask() {
		LookData data = image(128, 128, 0, 0, 8, 8, 120, 120, 128, 128);
		Look look = addLook(data, true);
		drawing = true;
		look.setSize(189.75f, 232.5f);
		look.setScaling(Scaling.fit);
		look.setOrigin(42.75f, 17.5f);
		look.setColor(0.2f, 0.4f, 0.6f, 0.4f);
		look.setTransparencyInUserInterfaceDimensionUnit(50f);
		look.draw(batch, 0.1f);
		assertEquals(1, quads.size());
		assertSpans(look, quads.get(0));

		look.setPosition(3.25f, -19.5f);
		look.setScale(-1.25f, 2.75f);
		look.setRotation(31.5f);
		look.setColor(0.6f, 0.4f, 0.2f, 0.8f);
		look.draw(batch, 0.1f);
		assertSpans(look, quads.get(1));

		TextureRegion region = data.getTextureRegion();
		region.setRegion(32, 9, 128, 128);
		region.flip(true, true);
		look.draw(batch, 0.1f);
		assertSpans(look, quads.get(2));
		look.setSize(247f, 184f);
		look.setOrigin(0f, -4f);
		data.setPixmap(pixels(128, 128, 10, 13, 21, 27, 98, 114, 126, 120));
		look.draw(batch, 0.1f);
		assertSpans(look, quads.get(3));
	}

	@Test
	public void preparedCloneReusesShapeAcrossMovesAndRebuildsForCropAndRegionChanges() {
		LookData data = image(32, 16, 4, 3, 28, 15);
		Look look = addLook(data, true);
		drawing = true;
		look.setOrigin(4.5f, 2f);
		look.setScale(-1.25f, 1.5f);
		look.setRotation(37f);
		look.setPosition(4.25f, 3f);
		look.draw(batch, 1f);
		assertCrop(look, quads.get(0));
		look.setPosition(-123.25f, 10.75f);
		look.setColor(0.2f, 0.4f, 0.6f, 0.5f);
		look.draw(batch, 1f);
		assertCrop(look, quads.get(1));
		look.setRotation(-42.5f);
		look.setScale(0.8f, -1.1f);
		look.setSize(64f, 32f);
		look.draw(batch, 1f);
		assertCrop(look, quads.get(2));
		data.setPixmap(pixels(32, 16, 1, 2, 12, 13));
		look.draw(batch, 1f);
		assertCrop(look, quads.get(3));
		Texture other = mock(Texture.class);
		when(other.getWidth()).thenReturn(1024);
		when(other.getHeight()).thenReturn(512);
		TextureRegion region = data.getTextureRegion();
		region.setTexture(other);
		region.setRegion(41, 29, 32, 16);
		region.flip(true, true);
		look.draw(batch, 1f);
		assertSame(other, textures.get(4));
		assertCrop(look, quads.get(4));
		look.maskBufferName = "clip";
		look.draw(batch, 1f);
		assertEquals(5, quads.size());
		assertEquals(6, programs.size());
	}

	@Test
	public void cloneRechecksSpanThresholdAfterScaleChanges() {
		Look look = addLook(image(128, 128, 0, 0, 8, 8, 120, 120, 128, 128), true);
		drawing = true;
		look.setScale(0.25f);
		look.draw(batch, 1f);
		assertEquals(20, quads.get(0).length);
		look.setScale(1f);
		look.draw(batch, 1f);
		assertEquals(40, quads.get(1).length);
		look.setScale(0.25f);
		look.draw(batch, 1f);
		assertArrayEquals(quads.get(0), quads.get(2), 0f);
	}

	@Test
	public void noAlphaChannelUsesWholeRegionAndEmptyMaskEmitsNothing() {
		LookData data = image(32, 16);
		when(data.getPixmap().getFormat()).thenReturn(Pixmap.Format.RGB888);
		Look look = addLook(data, true);
		drawing = true;
		look.setPosition(5f, 6f);
		look.draw(batch, 1f);
		float color = Color.WHITE_FLOAT_BITS;
		float u = 12f / 512f;
		float v = 20f / 256f;
		float u2 = 44f / 512f;
		float v2 = 36f / 256f;
		assertArrayEquals(new float[] {
				5f, 6f, color, u, v2, 5f, 22f, color, u, v,
				37f, 22f, color, u2, v, 37f, 6f, color, u2, v2
		}, quads.get(0), 0f);
		data.setPixmap(pixels(32, 16));
		look.draw(batch, 1f);
		assertEquals(1, programs.size());
	}

	private static void assertSpans(Look look, float[] actual) {
		TextureRegion region = look.getLookData().getTextureRegion();
		LookData.AlphaMask mask = look.getLookData().getAlphaMask();
		int[] spans = mask.getDrawSpans();
		assertTrue(spans.length >= 8);
		assertEquals(spans.length * 5, actual.length);
		float cos = MathUtils.cosDeg(look.getRotation());
		float sin = MathUtils.sinDeg(look.getRotation());
		for (int i = 0; i < spans.length; i += 4) {
			for (int corner = 0; corner < 4; corner++) {
				boolean right = corner >= 2;
				boolean bottom = corner == 0 || corner == 3;
				int px = spans[i + (right ^ region.isFlipX() ? 2 : 0)];
				int py = spans[i + (bottom ^ region.isFlipY() ? 3 : 1)];
				int dx = region.isFlipX() ? mask.getImageWidth() - px : px;
				int dy = region.isFlipY() ? py : mask.getImageHeight() - py;
				float x = (look.getImageX() + dx * look.getImageWidth() / mask.getImageWidth()
						- look.getOriginX()) * look.getScaleX();
				float y = (look.getImageY() + dy * look.getImageHeight() / mask.getImageHeight()
						- look.getOriginY()) * look.getScaleY();
				int p = (i + corner) * 5;
				assertEquals(look.getX() + look.getOriginX() + cos * x - sin * y, actual[p], 0f);
				assertEquals(look.getY() + look.getOriginY() + sin * x + cos * y, actual[p + 1], 0f);
				assertEquals(tint(look), actual[p + 2], 0f);
				assertEquals((region.getRegionX() + px) / 512f, actual[p + 3], 0f);
				assertEquals((region.getRegionY() + py) / 256f, actual[p + 4], 0f);
			}
		}
	}

	private static void assertCrop(Look look, float[] actual) {
		TextureRegion region = look.getLookData().getTextureRegion();
		LookData.AlphaMask mask = look.getLookData().getAlphaMask();
		int width = mask.getCropMaxX() - mask.getCropMinX();
		int height = mask.getCropMaxY() - mask.getCropMinY();
		float sx = look.getImageWidth() / mask.getImageWidth();
		float sy = look.getImageHeight() / mask.getImageHeight();
		float dx = (region.isFlipX() ? mask.getImageWidth() - mask.getCropMaxX() : mask.getCropMinX()) * sx;
		float dy = (region.isFlipY() ? mask.getCropMinY() : mask.getImageHeight() - mask.getCropMaxY()) * sy;
		com.badlogic.gdx.graphics.g2d.Sprite expected = new com.badlogic.gdx.graphics.g2d.Sprite(region.getTexture(),
				region.getRegionX() + mask.getCropMinX(), region.getRegionY() + mask.getCropMinY(), width, height);
		expected.flip(region.isFlipX(), region.isFlipY());
		expected.setBounds(look.getX() + dx, look.getY() + dy, width * sx, height * sy);
		expected.setOrigin(look.getOriginX() - dx, look.getOriginY() - dy);
		expected.setRotation(look.getRotation());
		expected.setScale(look.getScaleX(), look.getScaleY());
		expected.setPackedColor(tint(look));
		// libGDX Sprite computes corner four after translation, SpriteBatch computes it before.
		float[] reference = expected.getVertices();
		assertEquals(reference.length, actual.length);
		for (int i = 0; i < actual.length; i++) {
			assertEquals("vertex component " + i, reference[i], actual[i], i == 15 || i == 16 ? 0.0001f : 0f);
		}
	}

	private static float tint(Look look) {
		Color color = look.getColor();
		return Color.toFloatBits(color.r, color.g, color.b, color.a * look.getAlpha());
	}
}
