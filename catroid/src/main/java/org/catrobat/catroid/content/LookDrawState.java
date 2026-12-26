package org.catrobat.catroid.content;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;

import org.catrobat.catroid.common.LookData.AlphaMask;

// Reused by one Look. PhysicsLook getters can synchronize the actor with the body.
final class LookDrawState {
	float x, y, width, height;
	float originX, originY, scaleX, scaleY, rotation;
	float centerX, centerY;
	float cos = 1f;
	float sin;
	float imageX, imageY, imageWidth, imageHeight;
	float u, v, u2, v2;
	boolean flipX, flipY;
	boolean originalRegion;
	int regionWidth, regionHeight;
	AlphaMask mask;
	Color color;
	float alpha;
	int blendSrc, blendDst;
	Matrix4 projection, transform;
	boolean cullSpans;
	float minX, minY, maxX, maxY;

	void capture(Look look, Batch batch, boolean image, TextureRegion region) {
		if (image) {
			look.validate();
			imageX = look.getImageX();
			imageY = look.getImageY();
			imageWidth = look.getImageWidth();
			imageHeight = look.getImageHeight();
		}
		x = look.getX();
		y = look.getY();
		width = look.getWidth();
		height = look.getHeight();
		originX = look.getOriginX();
		originY = look.getOriginY();
		scaleX = look.getScaleX();
		scaleY = look.getScaleY();
		centerX = x + originX;
		centerY = y + originY;
		float degrees = look.getRotation();
		if (rotation != degrees) {
			rotation = degrees;
			cos = MathUtils.cosDeg(degrees);
			sin = MathUtils.sinDeg(degrees);
		}
		color = look.getColor();
		alpha = look.alpha;
		projection = batch.getProjectionMatrix();
		transform = batch.getTransformMatrix();
		blendSrc = batch.getBlendSrcFunc();
		blendDst = batch.getBlendDstFunc();
		cullSpans = false;
		originalRegion = image && region != null && look.lookData != null && region == look.lookData.peekTextureRegion();
		mask = originalRegion ? look.lookData.peekAlphaMask() : null;
		if (region != null) {
			regionWidth = region.getRegionWidth();
			regionHeight = region.getRegionHeight();
			u = region.getU();
			v = region.getV();
			u2 = region.getU2();
			v2 = region.getV2();
			flipX = region.isFlipX();
			flipY = region.isFlipY();
		}
	}

	void setBatchColor(Batch batch) {
		batch.setColor(color.r, color.g, color.b, color.a * alpha);
	}

	void drawFullRegion(Batch batch, TextureRegion region) {
		setBatchColor(batch);
		if (scaleX == 1f && scaleY == 1f && rotation == 0f) {
			batch.draw(region, x + imageX, y + imageY, imageWidth, imageHeight);
		} else {
			batch.draw(region, x + imageX, y + imageY, originX - imageX, originY - imageY,
					imageWidth, imageHeight, scaleX, scaleY, rotation);
		}
	}
}
