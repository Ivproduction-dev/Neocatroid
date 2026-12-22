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

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.preference.PreferenceManager;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.Spinner;
import android.graphics.drawable.Drawable;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import org.catrobat.catroid.R;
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
	private int baseSoftBackgroundResourceId;
	private int currentSoftBackgroundResourceId;
	private boolean softTopNotch = true;
	private boolean softBottomTail = true;
	private boolean softStateInitialized;
	private ValueAnimator morphAnimator;
	private Drawable morphTargetDrawable;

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

	public void setBaseSoftBackgroundResourceId(int resourceId) {
		baseSoftBackgroundResourceId = resourceId;
	}

	public int getBaseSoftBackgroundResourceId() {
		return baseSoftBackgroundResourceId;
	}

	public void setSoftBackgroundVariantResource(int resourceId, boolean topNotch, boolean bottomTail, boolean animate) {
		if (resourceId == 0) {
			return;
		}
		boolean stateChanged = softStateInitialized && (topNotch != softTopNotch || bottomTail != softBottomTail);
		boolean resourceChanged = resourceId != currentSoftBackgroundResourceId;
		if (!stateChanged && !resourceChanged) {
			return;
		}
		if (scratchApplied) {
			finishMorph();
			currentSoftBackgroundResourceId = resourceId;
			softTopNotch = topNotch;
			softBottomTail = bottomTail;
			softStateInitialized = true;
			savedBrickBackground = ContextCompat.getDrawable(getContext(), resourceId);
			return;
		}
		if (animate && softStateInitialized && resourceChanged && isAttachedToWindow() && getBackground() != null) {
			startMorph(resourceId, topNotch, bottomTail);
			return;
		}
		finishMorph();
		currentSoftBackgroundResourceId = resourceId;
		softTopNotch = topNotch;
		softBottomTail = bottomTail;
		softStateInitialized = true;
		if (resourceChanged) {
			setBackgroundResource(resourceId);
		}
	}

	public void setSoftBackgroundTransition(int resourceId, boolean topNotch, boolean bottomTail,
			int previousResourceId, boolean previousTopNotch, boolean previousBottomTail) {
		if (resourceId == 0) {
			return;
		}
		if (scratchApplied) {
			setSoftBackgroundVariantResource(resourceId, topNotch, bottomTail, false);
			return;
		}
		finishMorph();
		if (previousResourceId == 0 || previousResourceId == resourceId) {
			currentSoftBackgroundResourceId = resourceId;
			softTopNotch = topNotch;
			softBottomTail = bottomTail;
			softStateInitialized = true;
			setBackgroundResource(resourceId);
			return;
		}
		Drawable oldBackground = ContextCompat.getDrawable(getContext(), previousResourceId);
		Drawable newBackground = ContextCompat.getDrawable(getContext(), resourceId);
		startMorphDrawables(oldBackground, newBackground,
				previousTopNotch, previousBottomTail, topNotch, bottomTail, resourceId);
	}

	private void startMorph(int resourceId, boolean topNotch, boolean bottomTail) {
		finishMorph();
		Drawable oldBackground = getBackground();
		Drawable newBackground = ContextCompat.getDrawable(getContext(), resourceId);
		startMorphDrawables(oldBackground, newBackground,
				softTopNotch, softBottomTail, topNotch, bottomTail, resourceId);
	}

	private void startMorphDrawables(Drawable oldBackground, Drawable newBackground,
			boolean oldTopNotch, boolean oldBottomTail,
			boolean topNotch, boolean bottomTail, int resourceId) {
		if (oldBackground == null || newBackground == null) {
			currentSoftBackgroundResourceId = resourceId;
			softTopNotch = topNotch;
			softBottomTail = bottomTail;
			softStateInitialized = true;
			setBackgroundResource(resourceId);
			return;
		}
		MorphBackgroundDrawable morph = new MorphBackgroundDrawable(oldBackground, newBackground,
				oldTopNotch, oldBottomTail, topNotch, bottomTail,
				getResources().getDisplayMetrics().density);
		currentSoftBackgroundResourceId = resourceId;
		softTopNotch = topNotch;
		softBottomTail = bottomTail;
		softStateInitialized = true;
		morphTargetDrawable = newBackground;
		final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
		animator.setDuration(220L);
		animator.setInterpolator(new DecelerateInterpolator());
		animator.addUpdateListener(animation -> morph.setProgress((float) animation.getAnimatedValue()));
		animator.addListener(new AnimatorListenerAdapter() {
			@Override
			public void onAnimationEnd(Animator animation) {
				if (animation != morphAnimator) {
					return;
				}
				morphAnimator = null;
				Drawable target = morphTargetDrawable;
				morphTargetDrawable = null;
				if (target != null && getBackground() == morph) {
					if (scratchApplied) {
						savedBrickBackground = target;
					} else {
						setBackground(target);
					}
				}
			}
		});
		morphAnimator = animator;
		setBackground(morph);
		animator.start();
	}

	private void finishMorph() {
		if (morphAnimator != null) {
			ValueAnimator animator = morphAnimator;
			morphAnimator = null;
			animator.cancel();
		}
		if (morphTargetDrawable != null) {
			Drawable target = morphTargetDrawable;
			morphTargetDrawable = null;
			if (scratchApplied) {
				savedBrickBackground = target;
			} else if (getBackground() instanceof MorphBackgroundDrawable) {
				setBackground(target);
			}
		}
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
		finishMorph();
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
		finishMorph();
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
			super.draw(canvas);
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
