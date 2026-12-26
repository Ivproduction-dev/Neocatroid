package org.catrobat.catroid.content;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;

import org.catrobat.catroid.common.LookData.AlphaMask;

final class LookSpanGeometry {
	// Each span stores the two local corners, UVs, and the center and half-extents for clipping.
	private static final int STRIDE = 12;
	private static final int QUAD = 20;
	private int[] spans;
	private float imageX, imageY, imageWidth, imageHeight, originX, originY;
	private int regionX, regionY, textureWidth, textureHeight;
	private boolean flipX, flipY;
	private float[] local;
	private float[] vertices;

	void prepare(LookDrawState state, AlphaMask mask, int[] rectangles, TextureRegion region, Texture texture) {
		int rx = region.getRegionX();
		int ry = region.getRegionY();
		int tw = texture.getWidth();
		int th = texture.getHeight();
		// The span array belongs to one immutable AlphaMask and is replaced with it.
		if (spans == rectangles && imageX == state.imageX && imageY == state.imageY
				&& imageWidth == state.imageWidth && imageHeight == state.imageHeight
				&& originX == state.originX && originY == state.originY
				&& flipX == state.flipX && flipY == state.flipY
				&& regionX == rx && regionY == ry && textureWidth == tw && textureHeight == th) {
			return;
		}
		int count = rectangles.length / 4;
		if (local == null || local.length < count * STRIDE) {
			local = new float[count * STRIDE];
			vertices = new float[count * QUAD];
		}
		spans = rectangles;
		imageX = state.imageX;
		imageY = state.imageY;
		imageWidth = state.imageWidth;
		imageHeight = state.imageHeight;
		originX = state.originX;
		originY = state.originY;
		flipX = state.flipX;
		flipY = state.flipY;
		regionX = rx;
		regionY = ry;
		textureWidth = tw;
		textureHeight = th;
		int width = mask.getImageWidth();
		int height = mask.getImageHeight();
		float pixelX = imageWidth / width;
		float pixelY = imageHeight / height;
		float invWidth = 1f / tw;
		float invHeight = 1f / th;
		for (int i = 0, p = 0; i < rectangles.length; i += 4, p += STRIDE) {
			int x0 = rectangles[i];
			int y0 = rectangles[i + 1];
			int x1 = rectangles[i + 2];
			int y1 = rectangles[i + 3];
			int left = flipX ? width - x1 : x0;
			int right = flipX ? width - x0 : x1;
			int bottom = flipY ? y0 : height - y1;
			int top = flipY ? y1 : height - y0;
			local[p] = imageX + left * imageWidth / width - originX;
			local[p + 1] = imageY + bottom * imageHeight / height - originY;
			local[p + 2] = imageX + right * imageWidth / width - originX;
			local[p + 3] = imageY + top * imageHeight / height - originY;
			local[p + 4] = (rx + (flipX ? x1 : x0)) * invWidth;
			local[p + 5] = (ry + (flipY ? y0 : y1)) * invHeight;
			local[p + 6] = (rx + (flipX ? x0 : x1)) * invWidth;
			local[p + 7] = (ry + (flipY ? y1 : y0)) * invHeight;

			// Preserve the original rounding at the camera edges: clipping divides before multiplying.
			float l = imageX + left * pixelX;
			float r = imageX + right * pixelX;
			float b = imageY + bottom * pixelY;
			float t = imageY + top * pixelY;
			local[p + 8] = (l + r) * 0.5f - originX;
			local[p + 9] = (b + t) * 0.5f - originY;
			local[p + 10] = (r - l) * 0.5f;
			local[p + 11] = (t - b) * 0.5f;
		}
	}

	void draw(Batch batch, Texture texture, LookDrawState state) {
		float absCos = Math.abs(state.cos);
		float absSin = Math.abs(state.sin);
		int length = spans.length / 4 * STRIDE;
		int out = 0;
		float packed = 0f;
		for (int p = 0; p < length; p += STRIDE) {
			if (state.cullSpans) {
				float cx = local[p + 8] * state.scaleX;
				float cy = local[p + 9] * state.scaleY;
				float hw = Math.abs(local[p + 10] * state.scaleX);
				float hh = Math.abs(local[p + 11] * state.scaleY);
				float x = state.centerX + state.cos * cx - state.sin * cy;
				float y = state.centerY + state.sin * cx + state.cos * cy;
				float dx = absCos * hw + absSin * hh;
				float dy = absSin * hw + absCos * hh;
				if (x + dx < state.minX || x - dx > state.maxX || y + dy < state.minY || y - dy > state.maxY) {
					continue;
				}
			}
			if (out == 0) {
				state.setBatchColor(batch);
				packed = batch.getPackedColor();
			}
			float left = local[p] * state.scaleX;
			float bottom = local[p + 1] * state.scaleY;
			float right = local[p + 2] * state.scaleX;
			float top = local[p + 3] * state.scaleY;
			float x1 = state.centerX + state.cos * left;
			float x2 = state.centerX + state.cos * right;
			float y1 = state.centerY + state.sin * left;
			float y2 = state.centerY + state.sin * right;
			float sinB = state.sin * bottom;
			float sinT = state.sin * top;
			float cosB = state.cos * bottom;
			float cosT = state.cos * top;
			vertex(out, x1 - sinB, y1 + cosB, packed, local[p + 4], local[p + 5]);
			vertex(out + 5, x1 - sinT, y1 + cosT, packed, local[p + 4], local[p + 7]);
			vertex(out + 10, x2 - sinT, y2 + cosT, packed, local[p + 6], local[p + 7]);
			vertex(out + 15, x2 - sinB, y2 + cosB, packed, local[p + 6], local[p + 5]);
			out += QUAD;
		}
		if (out != 0) {
			batch.draw(texture, vertices, 0, out);
		}
	}

	private void vertex(int i, float x, float y, float color, float u, float v) {
		vertices[i] = x;
		vertices[i + 1] = y;
		vertices[i + 2] = color;
		vertices[i + 3] = u;
		vertices[i + 4] = v;
	}
}
