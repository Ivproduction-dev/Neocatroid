package org.catrobat.catroid.content;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;

import org.catrobat.catroid.common.LookData.AlphaMask;

// One prepared quad per ordinary clone. Position and tint can change independently of its shape.
final class CloneQuad {
	private final float[] vertices = new float[20];
	private final float[] corners = new float[8];
	private AlphaMask mask;
	private float imageX, imageY, imageWidth, imageHeight;
	private float originX, originY, scaleX, scaleY, rotation;
	private float u, v, u2, v2;
	private int textureWidth, textureHeight;
	private float offsetX, offsetY, pivotX, pivotY;
	private float lastX, lastY;

	boolean matches(LookDrawState state, Texture texture) {
		return mask == state.mask && imageX == state.imageX && imageY == state.imageY
				&& imageWidth == state.imageWidth && imageHeight == state.imageHeight
				&& originX == state.originX && originY == state.originY
				&& scaleX == state.scaleX && scaleY == state.scaleY && rotation == state.rotation
				&& u == state.u && v == state.v && u2 == state.u2 && v2 == state.v2
				&& textureWidth == texture.getWidth() && textureHeight == texture.getHeight();
	}

	void prepare(LookDrawState state, TextureRegion region, Texture texture,
			float cropX, float cropY, float width, float height) {
		mask = state.mask;
		imageX = state.imageX;
		imageY = state.imageY;
		imageWidth = state.imageWidth;
		imageHeight = state.imageHeight;
		originX = state.originX;
		originY = state.originY;
		scaleX = state.scaleX;
		scaleY = state.scaleY;
		rotation = state.rotation;
		u = state.u;
		v = state.v;
		u2 = state.u2;
		v2 = state.v2;
		textureWidth = texture.getWidth();
		textureHeight = texture.getHeight();
		offsetX = cropX;
		offsetY = cropY;
		lastX = Float.NaN;
		if (mask == null) {
			setUV(u, v2, u2, v);
		} else {
			float invWidth = 1f / textureWidth;
			float invHeight = 1f / textureHeight;
			int rx = region.getRegionX();
			int ry = region.getRegionY();
			float left = (rx + mask.getCropMinX()) * invWidth;
			float right = (rx + mask.getCropMaxX()) * invWidth;
			float bottom = (ry + mask.getCropMaxY()) * invHeight;
			float top = (ry + mask.getCropMinY()) * invHeight;
			setUV(state.flipX ? right : left, state.flipY ? top : bottom,
					state.flipX ? left : right, state.flipY ? bottom : top);
		}

		// Image.draw skips the pivot for untransformed full regions. Crops always use it.
		boolean simple = mask == null && scaleX == 1f && scaleY == 1f && rotation == 0f;
		pivotX = simple ? 0f : originX - imageX - cropX;
		pivotY = simple ? 0f : originY - imageY - cropY;
		float x1 = -pivotX * scaleX;
		float y1 = -pivotY * scaleY;
		float x2 = (width - pivotX) * scaleX;
		float y2 = (height - pivotY) * scaleY;
		if (rotation == 0f) {
			corners[0] = corners[2] = x1;
			corners[1] = corners[7] = y1;
			corners[4] = corners[6] = x2;
			corners[3] = corners[5] = y2;
		} else {
			float cos = state.cos;
			float sin = state.sin;
			corners[0] = cos * x1 - sin * y1;
			corners[1] = sin * x1 + cos * y1;
			corners[2] = cos * x1 - sin * y2;
			corners[3] = sin * x1 + cos * y2;
			corners[4] = cos * x2 - sin * y2;
			corners[5] = sin * x2 + cos * y2;
			// Match SpriteBatch's fourth corner, including its rounding for rotated quads.
			corners[6] = corners[0] + (corners[4] - corners[2]);
			corners[7] = corners[5] - (corners[3] - corners[1]);
		}
	}

	private void setUV(float left, float bottom, float right, float top) {
		vertices[3] = vertices[8] = left;
		vertices[4] = vertices[19] = bottom;
		vertices[13] = vertices[18] = right;
		vertices[9] = vertices[14] = top;
	}

	void draw(Batch batch, Texture texture, LookDrawState state) {
		if (state.x != lastX || state.y != lastY) {
			lastX = state.x;
			lastY = state.y;
			float x = lastX + imageX + offsetX + pivotX;
			float y = lastY + imageY + offsetY + pivotY;
			for (int i = 0, p = 0; i < corners.length; i += 2, p += 5) {
				vertices[p] = corners[i] + x;
				vertices[p + 1] = corners[i + 1] + y;
			}
		}
		state.setBatchColor(batch);
		vertices[2] = vertices[7] = vertices[12] = vertices[17] = batch.getPackedColor();
		batch.draw(texture, vertices, 0, vertices.length);
	}
}
