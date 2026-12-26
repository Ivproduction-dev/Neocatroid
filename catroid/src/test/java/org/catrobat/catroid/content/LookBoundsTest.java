package org.catrobat.catroid.content;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Polygon;
import com.badlogic.gdx.math.Rectangle;

import org.catrobat.catroid.common.LookData;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class LookBoundsTest extends LookRenderFixture {
	@Test
	public void unrotatedHitboxMatchesPolygonIncludingNegativeDimensionsAndRounding() {
		Look look = new Look(null);
		look.setBounds(-0.1f, 35.1f, 19.3f, 7.3f);
		look.setWidthV(-1.2f);
		look.setHeightV(1.75f);
		Rectangle cached = look.getHitbox();
		for (float angle : new float[] {0f, 33.25f, -145f, 0f}) {
			look.setRotation(angle);
			float w = look.getWidthInUserInterfaceDimensionUnit();
			float h = look.getHeightInUserInterfaceDimensionUnit();
			float x = look.getXInUserInterfaceDimensionUnit() - w / 2f;
			float y = look.getYInUserInterfaceDimensionUnit() - h / 2f;
			Polygon reference = new Polygon(new float[] {x, y, x, y + h, x + w, y + h, x + w, y});
			reference.setOrigin(x + w / 2f, y + h / 2f);
			reference.setRotation(angle);
			assertEquals(reference.getBoundingRectangle(), look.getHitbox());
			assertSame(cached, look.getHitbox());
		}
	}

	@Test
	public void opaqueBoundsTrackFlipsOriginScaleAndEmptyReplacement() {
		LookData data = image(32, 16, 4, 3, 12, 15);
		Look look = addLook(data, true);
		look.setPosition(20f, 18f);
		look.setOrigin(6f, 4f);
		look.setScale(-2f, -1.5f);
		assertEquals(new Rectangle(14f, 8.5f, 16f, 18f), look.getOpaqueHitbox());
		data.getTextureRegion().flip(true, false);
		assertEquals(new Rectangle(-18f, 8.5f, 16f, 18f), look.getOpaqueHitbox());
		data.setPixmap(pixels(32, 16));
		assertEquals(new Rectangle(6f, 16f, 0f, 0f), look.getOpaqueHitbox());
	}

	@Test
	public void sameFrameTransformChangeDisablesWorldCullingAndPinnedLooksBypassIt() {
		Look look = addLook(image(32, 16, 0, 0, 32, 16), true);
		look.setRenderingContext(camera, viewport, uiStage);
		look.setPosition(300f, 300f);
		drawing = true;
		look.draw(batch, 1f);
		assertEquals(0, programs.size());
		transform.val[Matrix4.M30] = 0.125f;
		look.draw(batch, 1f);
		assertEquals(1, programs.size());
		transform.idt();
		look.draw(batch, 1f);
		assertEquals(1, programs.size());
		look.setStage(uiStage);
		look.draw(batch, 1f);
		assertEquals(2, programs.size());
	}
}
