package org.catrobat.catroid.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

public final class MorphBackgroundDrawable extends Drawable {

	private final Drawable oldDrawable;
	private final Drawable newDrawable;
	private final boolean oldTopNotch;
	private final boolean newTopNotch;
	private final boolean oldBottomTail;
	private final boolean newBottomTail;
	private final float density;
	private final Path bodyPath = new Path();
	private final Path tailPath = new Path();
	private final Path maskPath = new Path();
	private final Path cutoutPath = new Path();
	private float progress;

	public MorphBackgroundDrawable(Drawable oldDrawable, Drawable newDrawable,
			boolean oldTopNotch, boolean oldBottomTail,
			boolean newTopNotch, boolean newBottomTail, float density) {
		this.oldDrawable = oldDrawable;
		this.newDrawable = newDrawable;
		this.oldTopNotch = oldTopNotch;
		this.newTopNotch = newTopNotch;
		this.oldBottomTail = oldBottomTail;
		this.newBottomTail = newBottomTail;
		this.density = density;
	}

	public void setProgress(float progress) {
		this.progress = progress;
		invalidateSelf();
	}

	@Override
	public void draw(Canvas canvas) {
		Rect bounds = getBounds();
		int width = bounds.width();
		int height = bounds.height();
		if (width <= 0 || height <= 0) {
			return;
		}
		float pTop = oldTopNotch == newTopNotch ? (oldTopNotch ? 1f : 0f)
				: (oldTopNotch ? 1f - progress : progress);
		float pTail = oldBottomTail == newBottomTail ? (oldBottomTail ? 1f : 0f)
				: (oldBottomTail ? 1f - progress : progress);
		buildMask(width, height, pTop, pTail);
		oldDrawable.setBounds(bounds);
		newDrawable.setBounds(bounds);
		int saveCount = canvas.save();
		canvas.clipPath(maskPath);
		oldDrawable.draw(canvas);
		newDrawable.draw(canvas);
		canvas.restoreToCount(saveCount);
	}

	private void buildMask(int width, int height, float pTop, float pTail) {
		float d = density;
		float flatY = height - 9f * d;
		bodyPath.reset();
		bodyPath.addRect(0f, 0f, width, flatY, Path.Direction.CW);
		if (pTail > 0.001f) {
			tailPath.reset();
			tailPath.moveTo(11.2f * d, flatY);
			tailPath.cubicTo(14.7f * d, flatY + 3.3f * d * pTail,
					19.2f * d, flatY + 7.6f * d * pTail,
					22.6f * d, flatY + 9f * d * pTail);
			tailPath.cubicTo(26f * d, flatY + 7.6f * d * pTail,
					30.5f * d, flatY + 3.3f * d * pTail,
					34f * d, flatY);
			tailPath.close();
			maskPath.set(bodyPath);
			maskPath.op(tailPath, Path.Op.UNION);
		} else {
			maskPath.set(bodyPath);
		}
		if (pTop > 0.001f) {
			cutoutPath.reset();
			cutoutPath.moveTo(12f * d, 0f);
			cutoutPath.lineTo(20.2f * d, 5.47f * d * pTop);
			cutoutPath.cubicTo(21.1f * d, 6.07f * d * pTop,
					21.5f * d, 7.5f * d * pTop,
					22.5f * d, 7.5f * d * pTop);
			cutoutPath.cubicTo(23.5f * d, 7.5f * d * pTop,
					23.9f * d, 6.07f * d * pTop,
					24.8f * d, 5.47f * d * pTop);
			cutoutPath.lineTo(33f * d, 0f);
			cutoutPath.close();
			maskPath.op(cutoutPath, Path.Op.DIFFERENCE);
		}
	}

	@Override
	public void setAlpha(int alpha) {
		oldDrawable.setAlpha(alpha);
		newDrawable.setAlpha(alpha);
		invalidateSelf();
	}

	@Override
	public void setColorFilter(ColorFilter colorFilter) {
		oldDrawable.setColorFilter(colorFilter);
		newDrawable.setColorFilter(colorFilter);
		invalidateSelf();
	}

	@Override
	public int getOpacity() {
		return PixelFormat.TRANSLUCENT;
	}

	@Override
	public Drawable mutate() {
		oldDrawable.mutate();
		newDrawable.mutate();
		return this;
	}
}
