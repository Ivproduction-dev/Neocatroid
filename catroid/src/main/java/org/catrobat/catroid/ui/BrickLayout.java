/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.catrobat.catroid.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.animation.DecelerateInterpolator;
import android.preference.PreferenceManager;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Spinner;
import android.graphics.drawable.Drawable;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import org.catrobat.catroid.R;
import org.catrobat.catroid.common.Constants;
import org.catrobat.catroid.common.SharedPreferenceKeys;

import java.util.LinkedList;

public class BrickLayout extends ViewGroup {
	public static final int HORIZONTAL = 0;
	public static final int VERTICAL = 1;
	private final int minTextFieldWidthDp = 100;
	private final int linesToAllocate = 10;
	private final int elementsToAllocatePerLine = 10;

	private int layoutDirection = 1;
	private int horizontalSpacing = 0;
	private int verticalSpacing = 0;
	private int orientation = 0;
	protected boolean debugDraw = true;
	protected boolean userBrick = false;
	protected boolean usePng = false;
	private boolean redrawnMode;
	private SharedPreferences redrawnPreferences;
	private final SharedPreferences.OnSharedPreferenceChangeListener redrawnModeListener =
			(sharedPreferences, key) -> {
				if (SharedPreferenceKeys.REDRAWN_BRICK_MODE_PREFERENCE_KEY.equals(key)) {
					redrawnMode = sharedPreferences.getBoolean(key, false);
					applyScratchAppearance();
				}
			};
	private int scratchFillColor;
	private Drawable savedBrickBackground;
	private int savedPaddingTop = -1;
	private boolean scratchApplied;
	private boolean notchStateSet;
	private boolean topNotchClosedTarget;
	private boolean bottomNotchClosedTarget;
	private float topNotchClose;
	private float bottomNotchClose;
	private ValueAnimator notchAnimator;

	private static final int TAG_SAVED_BACKGROUND = R.id.scratch_saved_background;
	private static final int TAG_SAVED_TEXT_COLOR = R.id.scratch_saved_text_color;

	public static boolean isScratchMode(Context context) {
		if (context == null) {
			return false;
		}
		return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
				.getBoolean(SharedPreferenceKeys.REDRAWN_BRICK_MODE_PREFERENCE_KEY, false);
	}

	protected LinkedList<LineData> lines;

	public BrickLayout(Context context) {
		super(context);
		setLayoutDirection(context);
		allocateLineData();
		this.readStyleParameters(context, null);
	}

	public BrickLayout(Context context, AttributeSet attributeSet) {
		super(context, attributeSet);
		setLayoutDirection(context);
		allocateLineData();
		this.readStyleParameters(context, attributeSet);
	}

	public BrickLayout(Context context, AttributeSet attributeSet, int defStyle) {
		super(context, attributeSet, defStyle);
		setLayoutDirection(context);
		allocateLineData();
		this.readStyleParameters(context, attributeSet);
	}

	protected void allocateLineData() {
		lines = new LinkedList<>();
		for (int i = 0; i < linesToAllocate; i++) {
			allocateNewLine();
		}
	}

	private void setLayoutDirection(Context context) {
		if (context.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) {
			layoutDirection = -1;
		}
	}

	protected LineData allocateNewLine() {
		LineData lineData = new LineData();
		for (int i = 0; i < elementsToAllocatePerLine; i++) {
			lineData.elements.add(new ElementData(null, 0, 0, 0, 0));
		}
		lines.add(lineData);
		return lineData;
	}

	public int getPaddingLeft(int widthMeasureSpec) {
		if (!usePng) {
			return super.getPaddingLeft() + (int) (MeasureSpec.getSize(widthMeasureSpec) * 0.14);
		} else {
			return super.getPaddingLeft();
		}
	}

	@Override
	protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
		int sizeWidth = MeasureSpec.getSize(widthMeasureSpec) - this.getPaddingRight() - this.getPaddingLeft(widthMeasureSpec);
		int sizeHeight = MeasureSpec.getSize(heightMeasureSpec) - getPaddingTop() - getPaddingBottom();

		int modeWidth = MeasureSpec.getMode(widthMeasureSpec);
		int modeHeight = MeasureSpec.getMode(heightMeasureSpec);

		int lineHeightWithVerticalSpacing = 0;
		int lineHeight = 0;
		int lineLengthWithHorizontalSpacing = 0;
		int lineLength = 0;

		int prevLinePosition = 0;

		int controlMaxLength = 0;
		int controlMaxHeight = 0;

		for (LineData lineData : lines) {
			lineData.allowableTextFieldWidth = 0;
			lineData.height = 0;
			lineData.numberOfTextFields = 0;
			lineData.totalTextFieldWidth = 0;
			for (ElementData elementData : lineData.elements) {
				elementData.height = 0;
				elementData.width = 0;
				elementData.posY = 0;
				elementData.posX = 0;
				elementData.view = null;
			}
		}

		LineData currentLine = lines.getFirst();

		final int count = getChildCount();
		int elementInLineIndex = 0;

		int totalLengthOfContent = 0;
		for (int i = 0; i < count; i++) {
			final View child = getChildAt(i);
			if (child.getVisibility() == GONE) {
				continue;
			}

			int childSpacing = getHorizontalSpacing((LayoutParams) child.getLayoutParams());

			totalLengthOfContent += horizontalSpacing + childSpacing
					+ preLayoutMeasureWidth(child, sizeWidth, sizeHeight, modeWidth, modeHeight);
		}

		int childSpacing = 0;
		int combinedLengthOfPreviousLines = 0;
		for (int i = 0; i < count; i++) {
			final View child = getChildAt(i);
			if (child.getVisibility() == GONE) {
				continue;
			}

			LayoutParams layoutParams = (LayoutParams) child.getLayoutParams();
			childSpacing = getHorizontalSpacing(layoutParams);
			int childWidth;

			if (userBrick) {
				childWidth = child.getMeasuredWidth();
			} else {
				childWidth = preLayoutMeasureWidth(child, sizeWidth, sizeHeight, modeWidth, modeHeight);
			}

			childWidth += childSpacing;
			lineLength = lineLengthWithHorizontalSpacing + childWidth;
			lineLengthWithHorizontalSpacing = lineLength + horizontalSpacing;

			boolean newLine;
			if (userBrick) {
				newLine = lineLengthWithHorizontalSpacing >= sizeWidth;
			} else {
				newLine = layoutParams.newLine && (totalLengthOfContent - combinedLengthOfPreviousLines) > sizeWidth;
			}

			newLine = newLine || layoutParams.forceNewLine;

			boolean lastChildWasSpinner = false;
			if (i > 0) {
				lastChildWasSpinner = getChildAt(i - 1) instanceof Spinner;
			}

			newLine = newLine || child instanceof Spinner || lastChildWasSpinner;

			if (newLine) {
				int endingWidthOfLineMinusFields = (lineLength - (childWidth + horizontalSpacing + currentLine.totalTextFieldWidth));
				float allowableWidth = (float) (sizeWidth - (endingWidthOfLineMinusFields)) / currentLine.numberOfTextFields;
				currentLine.allowableTextFieldWidth = (int) Math.floor(allowableWidth) - childSpacing;

				currentLine = getNextLine(currentLine);

				combinedLengthOfPreviousLines += (lineLength - (childWidth + horizontalSpacing));
				lineLength = childWidth;
				lineLengthWithHorizontalSpacing = lineLength + horizontalSpacing;

				elementInLineIndex = 0;
			}

			getElement(currentLine, elementInLineIndex).view = child;
			elementInLineIndex++;

			if (layoutParams.editText) {
				currentLine.totalTextFieldWidth += childWidth;
				currentLine.numberOfTextFields++;
			}
		}

		int endingWidthOfLineMinusFields = (lineLength - currentLine.totalTextFieldWidth);
		float allowableWidth = (float) (sizeWidth - endingWidthOfLineMinusFields) / currentLine.numberOfTextFields;
		currentLine.allowableTextFieldWidth = (int) Math.floor(allowableWidth) - childSpacing;

		for (LineData lineData : lines) {
			for (ElementData elementData : lineData.elements) {
				if (elementData.view != null) {
					LayoutParams layoutParams = (LayoutParams) elementData.view.getLayoutParams();
					if (layoutParams.editText && lineData.allowableTextFieldWidth > 0 && elementData.view instanceof TextView) {
						((TextView) elementData.view).setMaxWidth(lineData.allowableTextFieldWidth);
					}
				}
			}
		}

		lineLengthWithHorizontalSpacing = 0;

		currentLine = lines.getFirst();

		boolean firstLine = true;
		for (LineData line : lines) {
			boolean newLine = !firstLine;
			for (ElementData element : line.elements) {
				View child = element.view;
				if (child == null || child.getVisibility() == GONE) {
					continue;
				}

				if (child instanceof Spinner) {
					child.measure(MeasureSpec.makeMeasureSpec(sizeWidth, MeasureSpec.EXACTLY), MeasureSpec
							.makeMeasureSpec(sizeHeight, modeHeight == MeasureSpec.EXACTLY ? MeasureSpec.AT_MOST
									: modeHeight));
				} else {
					child.measure(MeasureSpec.makeMeasureSpec(sizeWidth,
							modeWidth == MeasureSpec.EXACTLY ? MeasureSpec.AT_MOST : modeWidth), MeasureSpec
							.makeMeasureSpec(sizeHeight, modeHeight == MeasureSpec.EXACTLY ? MeasureSpec.AT_MOST
									: modeHeight));
				}

				LayoutParams layoutParams = (LayoutParams) child.getLayoutParams();

				int horizontalSpacing = this.getHorizontalSpacing(layoutParams);
				int verticalSpacing = this.getVerticalSpacing(layoutParams);

				int childWidth = child.getMeasuredWidth();
				int childHeight = child.getMeasuredHeight();

				lineLength = lineLengthWithHorizontalSpacing + childWidth;
				lineLengthWithHorizontalSpacing = lineLength + horizontalSpacing;

				if (newLine) {
					newLine = false;
					prevLinePosition = prevLinePosition + lineHeightWithVerticalSpacing;

					currentLine = getNextLine(currentLine);

					lineHeight = childHeight;
					lineLength = childWidth;
					lineHeightWithVerticalSpacing = childHeight + verticalSpacing;
					lineLengthWithHorizontalSpacing = lineLength + horizontalSpacing;
				}

				lineHeightWithVerticalSpacing = Math.max(lineHeightWithVerticalSpacing, childHeight + verticalSpacing);
				lineHeight = Math.max(lineHeight, childHeight);

				currentLine.height = lineHeight;

				int posX = getPaddingLeft(widthMeasureSpec) + lineLength - childWidth;
				int posY = getPaddingTop() + prevLinePosition;

				element.posX = posX;
				element.posY = posY;
				element.width = childWidth;
				element.height = childHeight;
				element.editText = layoutParams.editText;

				controlMaxLength = Math.max(controlMaxLength, lineLength);
				controlMaxHeight = prevLinePosition + lineHeight;
			}
			firstLine = false;
		}

		int x = controlMaxLength;
		int y = controlMaxHeight;

		y += getPaddingTop() + getPaddingBottom();

		int centerVertically = 0;
		if (y < getSuggestedMinimumHeight()) {
			centerVertically = (getSuggestedMinimumHeight() - y) / 2;
		}

		y = Math.max(y, getSuggestedMinimumHeight());

		for (LineData lineData : lines) {
			for (ElementData elementData : lineData.elements) {
				if (elementData.view != null) {
					int centerVerticallyWithinLine = 0;

					if (elementData.editText && elementData.view instanceof TextView) {
						TextView editText = (TextView) elementData.view;
						centerVerticallyWithinLine = Math.round(editText.getPaddingBottom() * 0.5f);
					}
					if (elementData.height < lineData.height) {
						centerVerticallyWithinLine = Math.round((lineData.height - elementData.height) * 0.5f);
					}

					elementData.posY += centerVertically + centerVerticallyWithinLine;
					LayoutParams layoutParams = (LayoutParams) elementData.view.getLayoutParams();
					layoutParams.setPosition(elementData.posX, elementData.posY);
				}
			}
		}

		this.setMeasuredDimension(resolveSize(x, widthMeasureSpec), resolveSize(y, heightMeasureSpec));
		this.applyLayoutDirection();
	}

	private void applyLayoutDirection() {
		this.setScaleX(layoutDirection);
		for (LineData line : lines) {
			for (ElementData element : line.elements) {
				View child = element.view;
				if (child != null && child.getVisibility() != GONE) {
					child.setScaleX(layoutDirection);
				}
			}
		}
	}

	private int preLayoutMeasureWidth(View child, int sizeWidth, int sizeHeight, int modeWidth, int modeHeight) {
		if (child instanceof Spinner) {
			child.measure(MeasureSpec.makeMeasureSpec(sizeWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(
					sizeHeight, modeHeight == MeasureSpec.EXACTLY ? MeasureSpec.AT_MOST : modeHeight));
		} else {
			child.measure(MeasureSpec.makeMeasureSpec(sizeWidth, modeWidth == MeasureSpec.EXACTLY ? MeasureSpec.AT_MOST
					: modeWidth), MeasureSpec.makeMeasureSpec(sizeHeight,
					modeHeight == MeasureSpec.EXACTLY ? MeasureSpec.AT_MOST : modeHeight));
		}

		Resources resources = getResources();
		LayoutParams layoutParams = (LayoutParams) child.getLayoutParams();

		int childWidth = child.getMeasuredWidth();
		if (layoutParams.editText) {
			childWidth = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, minTextFieldWidthDp,
					resources.getDisplayMetrics());
		}
		if (child instanceof Spinner) {
			childWidth = sizeWidth;
		}
		return childWidth;
	}

	protected LineData getNextLine(LineData currentLine) {
		int index = lines.indexOf(currentLine) + 1;
		if (index < lines.size()) {
			return lines.get(index);
		} else {
			return allocateNewLine();
		}
	}

	protected ElementData getElement(LineData currentLine, int elementInLineIndex) {
		if (elementInLineIndex < currentLine.elements.size()) {
			return currentLine.elements.get(elementInLineIndex);
		} else {
			ElementData elementData = new ElementData(null, 0, 0, 0, 0);
			currentLine.elements.add(elementData);
			return elementData;
		}
	}

	protected int getHorizontalSpacing(LayoutParams layoutParams) {
		int horizontalSpacing;
		if (layoutParams.horizontalSpacingSpecified()) {
			horizontalSpacing = layoutParams.horizontalSpacing;
		} else {
			horizontalSpacing = this.horizontalSpacing;
		}
		return horizontalSpacing;
	}

	protected int getVerticalSpacing(LayoutParams layoutParams) {
		int verticalSpacing;
		if (layoutParams.verticalSpacingSpecified()) {
			verticalSpacing = layoutParams.verticalSpacing;
		} else {
			verticalSpacing = this.verticalSpacing;
		}
		return verticalSpacing;
	}

	@Override
	protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
		final int count = getChildCount();
		for (int i = 0; i < count; i++) {
			View child = getChildAt(i);
			LayoutParams layoutParams = (LayoutParams) child.getLayoutParams();
			child.layout(layoutParams.positionX, layoutParams.positionY,
					layoutParams.positionX + child.getMeasuredWidth(),
					layoutParams.positionY + child.getMeasuredHeight());
		}
	}

	public void setNotchClosed(boolean topClosed, boolean bottomClosed) {
		boolean changed = !notchStateSet || topClosed != topNotchClosedTarget
				|| bottomClosed != bottomNotchClosedTarget;
		boolean animate = notchStateSet && changed && isAttachedToWindow();
		notchStateSet = true;
		topNotchClosedTarget = topClosed;
		bottomNotchClosedTarget = bottomClosed;
		if (notchAnimator != null) {
			notchAnimator.cancel();
			notchAnimator = null;
		}
		if (!animate) {
			topNotchClose = topClosed ? 1f : 0f;
			bottomNotchClose = bottomClosed ? 1f : 0f;
			invalidate();
			return;
		}
		final float startTop = topNotchClose;
		final float startBottom = bottomNotchClose;
		final float endTop = topClosed ? 1f : 0f;
		final float endBottom = bottomClosed ? 1f : 0f;
		notchAnimator = ValueAnimator.ofFloat(0f, 1f);
		notchAnimator.setDuration(220);
		notchAnimator.setInterpolator(new DecelerateInterpolator());
		notchAnimator.addUpdateListener(animation -> {
			float fraction = (float) animation.getAnimatedValue();
			topNotchClose = startTop + (endTop - startTop) * fraction;
			bottomNotchClose = startBottom + (endBottom - startBottom) * fraction;
			invalidate();
		});
		notchAnimator.start();
	}

	@Override
	protected void onAttachedToWindow() {
		super.onAttachedToWindow();
		redrawnPreferences = PreferenceManager.getDefaultSharedPreferences(getContext().getApplicationContext());
		redrawnMode = redrawnPreferences.getBoolean(
				SharedPreferenceKeys.REDRAWN_BRICK_MODE_PREFERENCE_KEY, false);
		redrawnPreferences.registerOnSharedPreferenceChangeListener(redrawnModeListener);
		applyScratchAppearance();
	}

	private void applyScratchAppearance() {
		boolean scratch = redrawnMode && scratchFillColor != 0;
		if (scratch == scratchApplied) {
			invalidate();
			return;
		}
		scratchApplied = scratch;
		if (scratch) {
			if (savedPaddingTop < 0) {
				savedPaddingTop = getPaddingTop();
			}
			if (getPaddingTop() > getPaddingBottom()) {
				setPadding(getPaddingLeft(), getPaddingBottom(), getPaddingRight(), getPaddingBottom());
			}
			if (savedBrickBackground == null) {
				savedBrickBackground = getBackground();
			}
			setBackground(null);
			Drawable pill = ContextCompat.getDrawable(getContext(), R.drawable.scratch_input_pill);
			int pillTextColor;
			try {
				pillTextColor = getResources().getColor(R.color.scratch_input_text);
			} catch (android.content.res.Resources.NotFoundException e) {
				pillTextColor = 0xFF212121;
			}
			for (int i = 0; i < getChildCount(); i++) {
				View child = getChildAt(i);
				if (!(child.getLayoutParams() instanceof LayoutParams)) {
					continue;
				}
				LayoutParams params = (LayoutParams) child.getLayoutParams();
				if (child instanceof TextView && params.editText) {
					if (child.getTag(TAG_SAVED_BACKGROUND) == null) {
						child.setTag(TAG_SAVED_BACKGROUND, child.getBackground());
						child.setTag(TAG_SAVED_TEXT_COLOR, ((TextView) child).getCurrentTextColor());
					}
					child.setBackground(pill);
					((TextView) child).setTextColor(pillTextColor);
				} else if (child instanceof Spinner) {
					if (child.getTag(TAG_SAVED_BACKGROUND) == null) {
						child.setTag(TAG_SAVED_BACKGROUND, child.getBackground());
					}
					child.setBackground(pill);
				}
			}
		} else {
			if (savedPaddingTop >= 0) {
				setPadding(getPaddingLeft(), savedPaddingTop, getPaddingRight(), getPaddingBottom());
				savedPaddingTop = -1;
			}
			if (savedBrickBackground != null) {
				setBackground(savedBrickBackground);
				savedBrickBackground = null;
			}
			for (int i = 0; i < getChildCount(); i++) {
				View child = getChildAt(i);
				Object savedBackground = child.getTag(TAG_SAVED_BACKGROUND);
				if (savedBackground instanceof Drawable || savedBackground == null) {
					child.setBackground((Drawable) savedBackground);
					child.setTag(TAG_SAVED_BACKGROUND, null);
				}
				Object savedTextColor = child.getTag(TAG_SAVED_TEXT_COLOR);
				if (child instanceof TextView && savedTextColor instanceof Integer) {
					((TextView) child).setTextColor((Integer) savedTextColor);
					child.setTag(TAG_SAVED_TEXT_COLOR, null);
				}
			}
		}
		requestLayout();
		invalidate();
	}

	@Override
	protected void onDetachedFromWindow() {
		if (notchAnimator != null) {
			notchAnimator.cancel();
			notchAnimator = null;
			topNotchClose = topNotchClosedTarget ? 1f : 0f;
			bottomNotchClose = bottomNotchClosedTarget ? 1f : 0f;
		}
		if (redrawnPreferences != null) {
			redrawnPreferences.unregisterOnSharedPreferenceChangeListener(redrawnModeListener);
			redrawnPreferences = null;
		}
		super.onDetachedFromWindow();
	}

	@Override
	public void draw(Canvas canvas) {
		if (getWidth() <= 0 || getHeight() <= 0) {
			super.draw(canvas);
			return;
		}
		if (!redrawnMode) {
			drawWithNotchState(canvas);
			return;
		}

		float cornerRadius = getResources().getDimension(R.dimen.redrawn_brick_corner_radius);
		RectF bounds = new RectF(1.0f, 1.0f, getWidth() - 1.0f, getHeight() - 1.0f);
		Path clipPath = new Path();
		clipPath.addRoundRect(bounds, cornerRadius, cornerRadius, Path.Direction.CW);

		int saveCount = canvas.save();
		if (scratchApplied && scratchFillColor != 0) {
			Paint fillPaint = createPaint(scratchFillColor);
			fillPaint.setStyle(Paint.Style.FILL);
			canvas.drawRoundRect(bounds, cornerRadius, cornerRadius, fillPaint);
		}
		canvas.clipPath(clipPath);
		super.draw(canvas);
		canvas.restoreToCount(saveCount);

		Paint borderPaint = createPaint(getResources().getColor(R.color.redrawn_brick_border));
		borderPaint.setStyle(Paint.Style.STROKE);
		borderPaint.setStrokeWidth(getResources().getDimension(R.dimen.redrawn_brick_border_width));
		canvas.drawRoundRect(bounds, cornerRadius, cornerRadius, borderPaint);

		Paint highlightPaint = createPaint(getResources().getColor(R.color.redrawn_brick_highlight));
		highlightPaint.setStyle(Paint.Style.STROKE);
		highlightPaint.setStrokeWidth(1.0f);
		RectF highlightBounds = new RectF(2.0f, 2.0f, getWidth() - 2.0f, getHeight() - 2.0f);
		canvas.drawRoundRect(highlightBounds, cornerRadius - 1.0f, cornerRadius - 1.0f, highlightPaint);
	}

	private void drawWithNotchState(Canvas canvas) {
		float density = getResources().getDisplayMetrics().density;
		float notchLeft = 9.5f * density;
		float notchRight = 36.5f * density;
		boolean soft = Constants.SOFT_BRICK_BACKGROUNDS == 1;
		float topNotchDepth = (soft ? 10f : 6f) * density;
		float bottomNotchDepth = (soft ? 8.5f : 4.5f) * density;
		float bottomBaseDepth = (soft ? 3.5f : 2.5f) * density;
		if (bottomNotchClose > 0f) {
			float borderY = getHeight() - bottomNotchDepth * bottomNotchClose;
			int saveCount = canvas.save();
			canvas.clipRect(0, 0, getWidth(), borderY);
			super.draw(canvas);
			canvas.restoreToCount(saveCount);
			saveCount = canvas.save();
			canvas.clipRect(0, borderY, notchLeft, getHeight());
			super.draw(canvas);
			canvas.restoreToCount(saveCount);
			saveCount = canvas.save();
			canvas.clipRect(notchRight, borderY, getWidth(), getHeight());
			super.draw(canvas);
			canvas.restoreToCount(saveCount);
			Drawable bottomBackground = getBackground();
			if (bottomBackground != null) {
				int baseSaveCount = canvas.save();
				canvas.clipRect(notchLeft, borderY - bottomBaseDepth * bottomNotchClose,
						notchRight, borderY);
				canvas.translate(0, bottomBaseDepth * 2f * bottomNotchClose);
				bottomBackground.draw(canvas);
				canvas.restoreToCount(baseSaveCount);
			}
			Paint shadowPaint = createPaint(0xFF000000);
			shadowPaint.setAlpha((int) (70 * bottomNotchClose));
			shadowPaint.setStrokeWidth(1.2f * density);
			canvas.drawLine(notchLeft, borderY - 2.2f * density, notchRight,
					borderY - 2.2f * density, shadowPaint);
			Paint borderPaint = createPaint(0xFF383838);
			borderPaint.setAlpha((int) (255 * bottomNotchClose));
			borderPaint.setStrokeWidth(1.8f * density);
			canvas.drawLine(notchLeft, borderY, notchRight, borderY, borderPaint);
		} else {
			super.draw(canvas);
		}
		Drawable background = getBackground();
		if (topNotchClose > 0f && background != null) {
			int saveCount = canvas.save();
			canvas.clipRect(notchLeft, 0, notchRight, topNotchDepth * topNotchClose + density);
			canvas.translate(0, -topNotchDepth * topNotchClose);
			background.draw(canvas);
			canvas.restoreToCount(saveCount);
			Paint shadowPaint = createPaint(0xFF000000);
			shadowPaint.setAlpha((int) (70 * topNotchClose));
			shadowPaint.setStrokeWidth(1.2f * density);
			canvas.drawLine(notchLeft, 3.2f * density, notchRight, 3.2f * density, shadowPaint);
			Paint borderPaint = createPaint(0xFF383838);
			borderPaint.setAlpha((int) (255 * topNotchClose));
			borderPaint.setStrokeWidth(1.8f * density);
			canvas.drawLine(notchLeft, density, notchRight, density, borderPaint);
		}
	}

	@Override
	protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
		boolean more = super.drawChild(canvas, child, drawingTime);
		this.drawDebugInfo(canvas, child);
		return more;
	}

	@Override
	protected boolean checkLayoutParams(ViewGroup.LayoutParams layoutParams) {
		return layoutParams instanceof LayoutParams;
	}

	@Override
	protected LayoutParams generateDefaultLayoutParams() {
		return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
	}

	@Override
	public LayoutParams generateLayoutParams(AttributeSet attributeSet) {
		return new LayoutParams(getContext(), attributeSet);
	}

	@Override
	protected LayoutParams generateLayoutParams(ViewGroup.LayoutParams layoutParameters) {
		return new LayoutParams(layoutParameters);
	}

	private void readStyleParameters(Context context, AttributeSet attributeSet) {
		TypedArray styledAttributes = context.obtainStyledAttributes(attributeSet, R.styleable.BrickLayout);
		try {
			scratchFillColor = styledAttributes.getColor(R.styleable.BrickLayout_scratchFill, 0);
			horizontalSpacing = styledAttributes.getDimensionPixelSize(R.styleable.BrickLayout_horizontalSpacing, 0);
			verticalSpacing = styledAttributes.getDimensionPixelSize(R.styleable.BrickLayout_verticalSpacing, 0);
			orientation = styledAttributes.getInteger(R.styleable.BrickLayout_orientation, HORIZONTAL);
			debugDraw = styledAttributes.getBoolean(R.styleable.BrickLayout_debugDraw, false);
			userBrick = styledAttributes.getBoolean(R.styleable.BrickLayout_userDefinedBrick, false);
			usePng = styledAttributes.getBoolean(R.styleable.BrickLayout_usePng, false);
		} finally {
			styledAttributes.recycle();
		}
		BrickBackgrounds.applySoftBackground(this, context, attributeSet);
	}

	public void drawDebugInfo(Canvas canvas, View child) {
		if (!debugDraw) {
			return;
		}

		Paint childPaint = this.createPaint(0xffffff00);
		Paint layoutPaint = this.createPaint(0xff00ff00);
		Paint newLinePaint = this.createPaint(0xffff0000);

		LayoutParams layoutParams = (LayoutParams) child.getLayoutParams();

		if (layoutParams.horizontalSpacing > 0) {
			float x = child.getRight();
			float y = child.getTop() + child.getHeight() / 2.0f;
			canvas.drawLine(x, y, x + layoutParams.horizontalSpacing, y, childPaint);
			canvas.drawLine(x + layoutParams.horizontalSpacing - 4.0f, y - 4.0f, x + layoutParams.horizontalSpacing, y,
					childPaint);
			canvas.drawLine(x + layoutParams.horizontalSpacing - 4.0f, y + 4.0f, x + layoutParams.horizontalSpacing, y,
					childPaint);
		} else if (this.horizontalSpacing > 0) {
			float x = child.getRight();
			float y = child.getTop() + child.getHeight() / 2.0f;
			canvas.drawLine(x, y, x + this.horizontalSpacing, y, layoutPaint);
			canvas.drawLine(x + this.horizontalSpacing - 4.0f, y - 4.0f, x + this.horizontalSpacing, y, layoutPaint);
			canvas.drawLine(x + this.horizontalSpacing - 4.0f, y + 4.0f, x + this.horizontalSpacing, y, layoutPaint);
		}

		if (layoutParams.verticalSpacing > 0) {
			float x = child.getLeft() + child.getWidth() / 2.0f;
			float y = child.getBottom();
			canvas.drawLine(x, y, x, y + layoutParams.verticalSpacing, childPaint);
			canvas.drawLine(x - 4.0f, y + layoutParams.verticalSpacing - 4.0f, x, y + layoutParams.verticalSpacing,
					childPaint);
			canvas.drawLine(x + 4.0f, y + layoutParams.verticalSpacing - 4.0f, x, y + layoutParams.verticalSpacing,
					childPaint);
		} else if (this.verticalSpacing > 0) {
			float x = child.getLeft() + child.getWidth() / 2.0f;
			float y = child.getBottom();
			canvas.drawLine(x, y, x, y + this.verticalSpacing, layoutPaint);
			canvas.drawLine(x - 4.0f, y + this.verticalSpacing - 4.0f, x, y + this.verticalSpacing, layoutPaint);
			canvas.drawLine(x + 4.0f, y + this.verticalSpacing - 4.0f, x, y + this.verticalSpacing, layoutPaint);
		}

		if (layoutParams.newLine) {
			if (orientation == HORIZONTAL) {
				float x = child.getLeft();
				float y = child.getTop() + child.getHeight() / 2.0f;
				canvas.drawLine(x, y - 6.0f, x, y + 6.0f, newLinePaint);
			} else {
				float x = child.getLeft() + child.getWidth() / 2.0f;
				float y = child.getTop();
				canvas.drawLine(x - 6.0f, y, x + 6.0f, y, newLinePaint);
			}
		}
	}

	protected Paint createPaint(int color) {
		Paint paint = new Paint();
		paint.setAntiAlias(true);
		paint.setColor(color);
		paint.setStrokeWidth(2.0f);
		return paint;
	}

	protected class LineData {
		public int totalTextFieldWidth;
		public int allowableTextFieldWidth;
		public int numberOfTextFields;
		public int height;
		public LinkedList<ElementData> elements;

		public LineData() {
			elements = new LinkedList<ElementData>();
		}
	}

	protected class ElementData {
		public int posX;
		public int posY;
		public int height;
		public int width;
		public boolean editText;
		public View view;

		public ElementData(View view, int posX, int posY, int childWidth, int childHeight) {
			this.posX = posX;
			this.posY = posY;
			this.height = childHeight;
			this.width = childWidth;
			this.view = view;
		}
	}

	public static class LayoutParams extends ViewGroup.LayoutParams {
		private static final int NO_SPACING = -1;

		private int positionX;
		private int positionY;
		private int horizontalSpacing = NO_SPACING;
		private int verticalSpacing = NO_SPACING;
		private boolean newLine = false;
		private boolean forceNewLine = false;
		private boolean editText = false;

		public enum InputType {
			NUMBER, TEXT
		}

		public LayoutParams(Context context, AttributeSet attributeSet) {
			super(context, attributeSet);
			this.readStyleParameters(context, attributeSet);
		}

		public LayoutParams(int width, int height) {
			super(width, height);
		}

		public LayoutParams(ViewGroup.LayoutParams layoutParams) {
			super(layoutParams);
		}

		public boolean horizontalSpacingSpecified() {
			return horizontalSpacing != NO_SPACING;
		}

		public boolean verticalSpacingSpecified() {
			return verticalSpacing != NO_SPACING;
		}

		public void setPosition(int x, int y) {
			this.positionX = x;
			this.positionY = y;
		}

		public void setHorizontalSpacing(int horizontalSpacing) {
			this.horizontalSpacing = horizontalSpacing;
		}

		public void setWidth(int width) {
			this.width = width;
		}

		public void setEditText(boolean editText) {
			this.editText = editText;
		}

		public void setNewLine(boolean newLine) {
			this.newLine = newLine;
		}

		public boolean getNewLine() {
			return newLine;
		}

		private void readStyleParameters(Context context, AttributeSet attributeSet) {
			TypedArray styledAttributes = context.obtainStyledAttributes(attributeSet,
					R.styleable.BrickLayout_Layout);

			try {
				horizontalSpacing = styledAttributes.getDimensionPixelSize(
						R.styleable.BrickLayout_Layout_layout_horizontalSpacing, NO_SPACING);
				verticalSpacing = styledAttributes.getDimensionPixelSize(
						R.styleable.BrickLayout_Layout_layout_verticalSpacing, NO_SPACING);
				newLine = styledAttributes.getBoolean(R.styleable.BrickLayout_Layout_layout_newLine, false);
				forceNewLine = styledAttributes.getBoolean(R.styleable.BrickLayout_Layout_layout_forceNewLine, false);
				editText =
						styledAttributes.getBoolean(R.styleable.BrickLayout_Layout_layout_editText,
								false);
			} finally {
				styledAttributes.recycle();
			}
		}
	}
}
