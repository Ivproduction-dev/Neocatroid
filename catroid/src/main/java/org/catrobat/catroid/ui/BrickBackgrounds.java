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
 * http://www.catrobat.org/license_additional_term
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

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.util.SparseIntArray;

import org.catrobat.catroid.R;
import org.catrobat.catroid.common.Constants;

public final class BrickBackgrounds {

	private static final SparseIntArray SOFT_BACKGROUNDS = new SparseIntArray();
	private static final SparseIntArray SOFT_TO_NO_BOTTOM = new SparseIntArray();
	private static final SparseIntArray SOFT_TO_FLAT_TOP = new SparseIntArray();
	private static final SparseIntArray SOFT_TO_FLAT_BOTH = new SparseIntArray();
	private static final SparseIntArray SOFT_TO_EVENT_NO_BOTTOM = new SparseIntArray();

	static {
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_blue, R.drawable.brick_1h_blue_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_cyan, R.drawable.brick_1h_cyan_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_darkblue, R.drawable.brick_1h_darkblue_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_darkgreen, R.drawable.brick_1h_darkgreen_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_gold, R.drawable.brick_1h_gold_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_green, R.drawable.brick_1h_green_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_olive, R.drawable.brick_1h_olive_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_orange, R.drawable.brick_1h_orange_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_pink, R.drawable.brick_1h_pink_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_red, R.drawable.brick_1h_red_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_violet, R.drawable.brick_1h_violet_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_white, R.drawable.brick_1h_white_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_winered, R.drawable.brick_1h_winered_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_yellow, R.drawable.brick_1h_yellow_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_blue, R.drawable.brick_2h_blue_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_brown_9, R.drawable.brick_2h_brown_9_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_cyan, R.drawable.brick_2h_cyan_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_darkgreen, R.drawable.brick_2h_darkgreen_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_gold, R.drawable.brick_2h_gold_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_green, R.drawable.brick_2h_green_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_olive, R.drawable.brick_2h_olive_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_orange, R.drawable.brick_2h_orange_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_pink, R.drawable.brick_2h_pink_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_red, R.drawable.brick_2h_red_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_violet, R.drawable.brick_2h_violet_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_winered, R.drawable.brick_2h_winered_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_yellow, R.drawable.brick_2h_yellow_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_blue, R.drawable.brick_3h_blue_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_cyan, R.drawable.brick_3h_cyan_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_gold, R.drawable.brick_3h_gold_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_green, R.drawable.brick_3h_green_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_olive, R.drawable.brick_3h_olive_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_orange, R.drawable.brick_3h_orange_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_phiro_green, R.drawable.brick_3h_phiro_green_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_pink, R.drawable.brick_3h_pink_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_red, R.drawable.brick_3h_red_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_violet, R.drawable.brick_3h_violet_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_winered, R.drawable.brick_3h_winered_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_yellow, R.drawable.brick_3h_yellow_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_blue_2h_when_9, R.drawable.brick_blue_2h_when_9_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_brown_1h_when_9, R.drawable.brick_brown_1h_when_9_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_brown_2h_when_9, R.drawable.brick_brown_2h_when_9_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_control_1h, R.drawable.brick_control_1h_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_control_2h, R.drawable.brick_control_2h_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_control_gold_1h, R.drawable.brick_control_gold_1h_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_control_gold_2h, R.drawable.brick_control_gold_2h_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_white_define_2h, R.drawable.brick_white_define_2h_soft);

		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_slate, R.drawable.brick_1h_slate_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_slate, R.drawable.brick_2h_slate_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_slate, R.drawable.brick_3h_slate_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_magenta, R.drawable.brick_1h_magenta_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_magenta, R.drawable.brick_2h_magenta_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_magenta, R.drawable.brick_3h_magenta_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_1h_admob, R.drawable.brick_1h_admob_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_2h_admob, R.drawable.brick_2h_admob_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_3h_admob, R.drawable.brick_3h_admob_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_note_1h, R.drawable.brick_note_1h_soft);

		SOFT_BACKGROUNDS.put(R.drawable.brick_blue_1h, R.drawable.brick_1h_blue_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_blue_2h, R.drawable.brick_2h_blue_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_brightgreen_3h, R.drawable.brick_3h_phiro_green_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_blue_2h_control, R.drawable.brick_blue_2h_when_9_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_blue_3h, R.drawable.brick_3h_blue_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_cyan_1h, R.drawable.brick_1h_cyan_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_cyan_2h, R.drawable.brick_2h_cyan_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_cyan_3h, R.drawable.brick_3h_cyan_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_darkblue_2h, R.drawable.brick_1h_darkblue_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_darkgreen_1h, R.drawable.brick_1h_darkgreen_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_darkgreen_2h, R.drawable.brick_2h_darkgreen_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_gold_1h, R.drawable.brick_1h_gold_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_gold_2h, R.drawable.brick_2h_gold_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_gold_1h_control, R.drawable.brick_control_gold_1h_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_gold_2h_control, R.drawable.brick_control_gold_2h_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_gold_3h, R.drawable.brick_3h_gold_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_green_1h, R.drawable.brick_1h_green_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_green_2h, R.drawable.brick_2h_green_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_green_3h, R.drawable.brick_3h_green_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_lightorange_1h, R.drawable.brick_1h_orange_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_lightorange_2h, R.drawable.brick_2h_orange_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_lightorange_2h_control, R.drawable.brick_control_2h_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_lightorange_3h, R.drawable.brick_3h_orange_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_olive_1h, R.drawable.brick_1h_olive_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_olive_2h, R.drawable.brick_2h_olive_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_olive_3h, R.drawable.brick_3h_olive_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_orange_1h, R.drawable.brick_1h_orange_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_orange_1h_control, R.drawable.brick_brown_1h_when_9_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_orange_2h, R.drawable.brick_2h_orange_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_orange_2h_control, R.drawable.brick_brown_2h_when_9_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_orange_3h, R.drawable.brick_3h_orange_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_pink_1h, R.drawable.brick_1h_pink_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_pink_2h, R.drawable.brick_2h_pink_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_pink_3h, R.drawable.brick_3h_pink_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_red_1h, R.drawable.brick_1h_red_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_red_2h, R.drawable.brick_2h_red_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_red_3h, R.drawable.brick_3h_red_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_violet_1h, R.drawable.brick_1h_violet_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_violet_2h, R.drawable.brick_2h_violet_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_violet_3h, R.drawable.brick_3h_violet_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_white_1h, R.drawable.brick_1h_white_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_white_2h_control, R.drawable.brick_white_define_2h_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_winered_1h, R.drawable.brick_1h_winered_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_winered_2h, R.drawable.brick_2h_winered_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_winered_3h, R.drawable.brick_3h_winered_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_yellow_1h, R.drawable.brick_1h_yellow_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_yellow_2h, R.drawable.brick_2h_yellow_soft);
		SOFT_BACKGROUNDS.put(R.drawable.brick_yellow_3h, R.drawable.brick_3h_yellow_soft);

		registerConnectionVariants();
	}

	private static void registerNormal(int soft, int noBottom, int flatTop, int flatBoth) {
		SOFT_TO_NO_BOTTOM.put(soft, noBottom);
		SOFT_TO_FLAT_TOP.put(soft, flatTop);
		SOFT_TO_FLAT_BOTH.put(soft, flatBoth);
	}

	private static void registerEvent(int soft, int noBottom) {
		SOFT_TO_EVENT_NO_BOTTOM.put(soft, noBottom);
	}

	private static void registerConnectionVariants() {
		registerNormal(R.drawable.brick_1h_admob_soft, R.drawable.brick_1h_admob_soft_no_bottom, R.drawable.brick_1h_admob_soft_flat_top, R.drawable.brick_1h_admob_soft_no_top);
		registerNormal(R.drawable.brick_1h_blue_soft, R.drawable.brick_1h_blue_soft_no_bottom, R.drawable.brick_1h_blue_soft_flat_top, R.drawable.brick_1h_blue_soft_no_top);
		registerNormal(R.drawable.brick_1h_cyan_soft, R.drawable.brick_1h_cyan_soft_no_bottom, R.drawable.brick_1h_cyan_soft_flat_top, R.drawable.brick_1h_cyan_soft_no_top);
		registerNormal(R.drawable.brick_1h_darkblue_soft, R.drawable.brick_1h_darkblue_soft_no_bottom, R.drawable.brick_1h_darkblue_soft_flat_top, R.drawable.brick_1h_darkblue_soft_no_top);
		registerNormal(R.drawable.brick_1h_darkgreen_soft, R.drawable.brick_1h_darkgreen_soft_no_bottom, R.drawable.brick_1h_darkgreen_soft_flat_top, R.drawable.brick_1h_darkgreen_soft_no_top);
		registerNormal(R.drawable.brick_1h_gold_soft, R.drawable.brick_1h_gold_soft_no_bottom, R.drawable.brick_1h_gold_soft_flat_top, R.drawable.brick_1h_gold_soft_no_top);
		registerNormal(R.drawable.brick_1h_green_soft, R.drawable.brick_1h_green_soft_no_bottom, R.drawable.brick_1h_green_soft_flat_top, R.drawable.brick_1h_green_soft_no_top);
		registerNormal(R.drawable.brick_1h_olive_soft, R.drawable.brick_1h_olive_soft_no_bottom, R.drawable.brick_1h_olive_soft_flat_top, R.drawable.brick_1h_olive_soft_no_top);
		registerNormal(R.drawable.brick_1h_orange_soft, R.drawable.brick_1h_orange_soft_no_bottom, R.drawable.brick_1h_orange_soft_flat_top, R.drawable.brick_1h_orange_soft_no_top);
		registerNormal(R.drawable.brick_1h_pink_soft, R.drawable.brick_1h_pink_soft_no_bottom, R.drawable.brick_1h_pink_soft_flat_top, R.drawable.brick_1h_pink_soft_no_top);
		registerNormal(R.drawable.brick_1h_red_soft, R.drawable.brick_1h_red_soft_no_bottom, R.drawable.brick_1h_red_soft_flat_top, R.drawable.brick_1h_red_soft_no_top);
		registerNormal(R.drawable.brick_1h_violet_soft, R.drawable.brick_1h_violet_soft_no_bottom, R.drawable.brick_1h_violet_soft_flat_top, R.drawable.brick_1h_violet_soft_no_top);
		registerNormal(R.drawable.brick_1h_white_soft, R.drawable.brick_1h_white_soft_no_bottom, R.drawable.brick_1h_white_soft_flat_top, R.drawable.brick_1h_white_soft_no_top);
		registerNormal(R.drawable.brick_1h_winered_soft, R.drawable.brick_1h_winered_soft_no_bottom, R.drawable.brick_1h_winered_soft_flat_top, R.drawable.brick_1h_winered_soft_no_top);
		registerNormal(R.drawable.brick_1h_yellow_soft, R.drawable.brick_1h_yellow_soft_no_bottom, R.drawable.brick_1h_yellow_soft_flat_top, R.drawable.brick_1h_yellow_soft_no_top);
		registerNormal(R.drawable.brick_2h_admob_soft, R.drawable.brick_2h_admob_soft_no_bottom, R.drawable.brick_2h_admob_soft_flat_top, R.drawable.brick_2h_admob_soft_no_top);
		registerNormal(R.drawable.brick_2h_blue_soft, R.drawable.brick_2h_blue_soft_no_bottom, R.drawable.brick_2h_blue_soft_flat_top, R.drawable.brick_2h_blue_soft_no_top);
		registerNormal(R.drawable.brick_2h_brown_9_soft, R.drawable.brick_2h_brown_9_soft_no_bottom, R.drawable.brick_2h_brown_9_soft_flat_top, R.drawable.brick_2h_brown_9_soft_no_top);
		registerNormal(R.drawable.brick_2h_cyan_soft, R.drawable.brick_2h_cyan_soft_no_bottom, R.drawable.brick_2h_cyan_soft_flat_top, R.drawable.brick_2h_cyan_soft_no_top);
		registerNormal(R.drawable.brick_2h_darkgreen_soft, R.drawable.brick_2h_darkgreen_soft_no_bottom, R.drawable.brick_2h_darkgreen_soft_flat_top, R.drawable.brick_2h_darkgreen_soft_no_top);
		registerNormal(R.drawable.brick_2h_gold_soft, R.drawable.brick_2h_gold_soft_no_bottom, R.drawable.brick_2h_gold_soft_flat_top, R.drawable.brick_2h_gold_soft_no_top);
		registerNormal(R.drawable.brick_2h_green_soft, R.drawable.brick_2h_green_soft_no_bottom, R.drawable.brick_2h_green_soft_flat_top, R.drawable.brick_2h_green_soft_no_top);
		registerNormal(R.drawable.brick_2h_olive_soft, R.drawable.brick_2h_olive_soft_no_bottom, R.drawable.brick_2h_olive_soft_flat_top, R.drawable.brick_2h_olive_soft_no_top);
		registerNormal(R.drawable.brick_2h_orange_soft, R.drawable.brick_2h_orange_soft_no_bottom, R.drawable.brick_2h_orange_soft_flat_top, R.drawable.brick_2h_orange_soft_no_top);
		registerNormal(R.drawable.brick_2h_pink_soft, R.drawable.brick_2h_pink_soft_no_bottom, R.drawable.brick_2h_pink_soft_flat_top, R.drawable.brick_2h_pink_soft_no_top);
		registerNormal(R.drawable.brick_2h_red_soft, R.drawable.brick_2h_red_soft_no_bottom, R.drawable.brick_2h_red_soft_flat_top, R.drawable.brick_2h_red_soft_no_top);
		registerNormal(R.drawable.brick_2h_violet_soft, R.drawable.brick_2h_violet_soft_no_bottom, R.drawable.brick_2h_violet_soft_flat_top, R.drawable.brick_2h_violet_soft_no_top);
		registerNormal(R.drawable.brick_2h_winered_soft, R.drawable.brick_2h_winered_soft_no_bottom, R.drawable.brick_2h_winered_soft_flat_top, R.drawable.brick_2h_winered_soft_no_top);
		registerNormal(R.drawable.brick_2h_yellow_soft, R.drawable.brick_2h_yellow_soft_no_bottom, R.drawable.brick_2h_yellow_soft_flat_top, R.drawable.brick_2h_yellow_soft_no_top);
		registerNormal(R.drawable.brick_3h_admob_soft, R.drawable.brick_3h_admob_soft_no_bottom, R.drawable.brick_3h_admob_soft_flat_top, R.drawable.brick_3h_admob_soft_no_top);
		registerNormal(R.drawable.brick_3h_blue_soft, R.drawable.brick_3h_blue_soft_no_bottom, R.drawable.brick_3h_blue_soft_flat_top, R.drawable.brick_3h_blue_soft_no_top);
		registerNormal(R.drawable.brick_3h_cyan_soft, R.drawable.brick_3h_cyan_soft_no_bottom, R.drawable.brick_3h_cyan_soft_flat_top, R.drawable.brick_3h_cyan_soft_no_top);
		registerNormal(R.drawable.brick_3h_gold_soft, R.drawable.brick_3h_gold_soft_no_bottom, R.drawable.brick_3h_gold_soft_flat_top, R.drawable.brick_3h_gold_soft_no_top);
		registerNormal(R.drawable.brick_3h_green_soft, R.drawable.brick_3h_green_soft_no_bottom, R.drawable.brick_3h_green_soft_flat_top, R.drawable.brick_3h_green_soft_no_top);
		registerNormal(R.drawable.brick_3h_olive_soft, R.drawable.brick_3h_olive_soft_no_bottom, R.drawable.brick_3h_olive_soft_flat_top, R.drawable.brick_3h_olive_soft_no_top);
		registerNormal(R.drawable.brick_3h_orange_soft, R.drawable.brick_3h_orange_soft_no_bottom, R.drawable.brick_3h_orange_soft_flat_top, R.drawable.brick_3h_orange_soft_no_top);
		registerNormal(R.drawable.brick_3h_phiro_green_soft, R.drawable.brick_3h_phiro_green_soft_no_bottom, R.drawable.brick_3h_phiro_green_soft_flat_top, R.drawable.brick_3h_phiro_green_soft_no_top);
		registerNormal(R.drawable.brick_3h_pink_soft, R.drawable.brick_3h_pink_soft_no_bottom, R.drawable.brick_3h_pink_soft_flat_top, R.drawable.brick_3h_pink_soft_no_top);
		registerNormal(R.drawable.brick_3h_red_soft, R.drawable.brick_3h_red_soft_no_bottom, R.drawable.brick_3h_red_soft_flat_top, R.drawable.brick_3h_red_soft_no_top);
		registerNormal(R.drawable.brick_3h_violet_soft, R.drawable.brick_3h_violet_soft_no_bottom, R.drawable.brick_3h_violet_soft_flat_top, R.drawable.brick_3h_violet_soft_no_top);
		registerNormal(R.drawable.brick_3h_winered_soft, R.drawable.brick_3h_winered_soft_no_bottom, R.drawable.brick_3h_winered_soft_flat_top, R.drawable.brick_3h_winered_soft_no_top);
		registerNormal(R.drawable.brick_3h_yellow_soft, R.drawable.brick_3h_yellow_soft_no_bottom, R.drawable.brick_3h_yellow_soft_flat_top, R.drawable.brick_3h_yellow_soft_no_top);
		registerNormal(R.drawable.brick_1h_slate_soft, R.drawable.brick_1h_slate_soft_no_bottom, R.drawable.brick_1h_slate_soft_flat_top, R.drawable.brick_1h_slate_soft_no_top);
		registerNormal(R.drawable.brick_2h_slate_soft, R.drawable.brick_2h_slate_soft_no_bottom, R.drawable.brick_2h_slate_soft_flat_top, R.drawable.brick_2h_slate_soft_no_top);
		registerNormal(R.drawable.brick_3h_slate_soft, R.drawable.brick_3h_slate_soft_no_bottom, R.drawable.brick_3h_slate_soft_flat_top, R.drawable.brick_3h_slate_soft_no_top);
		registerNormal(R.drawable.brick_note_1h_soft, R.drawable.brick_note_1h_soft_no_bottom, R.drawable.brick_note_1h_soft_flat_top, R.drawable.brick_note_1h_soft_no_top);
		registerEvent(R.drawable.brick_blue_2h_when_9_soft, R.drawable.brick_blue_2h_when_9_soft_no_bottom);
		registerEvent(R.drawable.brick_brown_1h_when_9_soft, R.drawable.brick_brown_1h_when_9_soft_no_bottom);
		registerEvent(R.drawable.brick_brown_2h_when_9_soft, R.drawable.brick_brown_2h_when_9_soft_no_bottom);
		registerEvent(R.drawable.brick_control_1h_soft, R.drawable.brick_control_1h_soft_no_bottom);
		registerEvent(R.drawable.brick_control_2h_soft, R.drawable.brick_control_2h_soft_no_bottom);
		registerEvent(R.drawable.brick_control_gold_1h_soft, R.drawable.brick_control_gold_1h_soft_no_bottom);
		registerEvent(R.drawable.brick_control_gold_2h_soft, R.drawable.brick_control_gold_2h_soft_no_bottom);
		registerEvent(R.drawable.brick_white_define_2h_soft, R.drawable.brick_white_define_2h_soft_no_bottom);
	}

	private BrickBackgrounds() {
		throw new AssertionError("No.");
	}

	public static void applySoftBackground(BrickLayout layout, Context context, AttributeSet attributeSet) {
		if (Constants.SOFT_BRICK_BACKGROUNDS != 1 || attributeSet == null) {
			return;
		}

		TypedArray backgroundAttributes = context.obtainStyledAttributes(attributeSet,
				new int[] { android.R.attr.background });
		int backgroundResourceId;
		try {
			backgroundResourceId = backgroundAttributes.getResourceId(0, 0);
		} finally {
			backgroundAttributes.recycle();
		}

		int softBackgroundResourceId = SOFT_BACKGROUNDS.get(backgroundResourceId, 0);
		if (softBackgroundResourceId != 0) {
			boolean topNotch = isNormalSoft(softBackgroundResourceId);
			boolean bottomTail = topNotch || isEventSoft(softBackgroundResourceId);
			layout.setBaseSoftBackgroundResourceId(softBackgroundResourceId);
			layout.setSoftBackgroundVariantResource(softBackgroundResourceId, topNotch, bottomTail, false);
			if (layout.getPaddingTop() > layout.getPaddingBottom()) {
				layout.setPadding(layout.getPaddingLeft(), layout.getPaddingBottom(),
						layout.getPaddingRight(), layout.getPaddingBottom());
			}
		}
	}

	private static boolean isNormalSoft(int softResourceId) {
		return SOFT_TO_NO_BOTTOM.indexOfKey(softResourceId) >= 0;
	}

	private static boolean isEventSoft(int softResourceId) {
		return SOFT_TO_EVENT_NO_BOTTOM.indexOfKey(softResourceId) >= 0;
	}

	public static void applyDefaultSoftBackground(BrickLayout layout) {
		if (Constants.SOFT_BRICK_BACKGROUNDS != 1) {
			return;
		}
		int softResourceId = layout.getBaseSoftBackgroundResourceId();
		if (softResourceId != 0) {
			boolean topNotch = isNormalSoft(softResourceId);
			boolean bottomTail = topNotch || isEventSoft(softResourceId);
			layout.setSoftBackgroundVariantResource(softResourceId, topNotch, bottomTail, false);
		}
	}

	private static int resolveVariantResource(int baseResourceId, boolean topNotch, boolean bottomTail) {
		int resourceId = baseResourceId;
		if (SOFT_TO_NO_BOTTOM.indexOfKey(baseResourceId) >= 0) {
			if (topNotch) {
				resourceId = bottomTail ? baseResourceId : SOFT_TO_NO_BOTTOM.get(baseResourceId);
			} else {
				resourceId = bottomTail ? SOFT_TO_FLAT_TOP.get(baseResourceId)
						: SOFT_TO_FLAT_BOTH.get(baseResourceId);
			}
		} else if (SOFT_TO_EVENT_NO_BOTTOM.indexOfKey(baseResourceId) >= 0) {
			resourceId = bottomTail ? baseResourceId : SOFT_TO_EVENT_NO_BOTTOM.get(baseResourceId);
		}
		return resourceId;
	}

	public static void applyConnectionState(BrickLayout layout, boolean topNotch, boolean bottomTail) {
		if (Constants.SOFT_BRICK_BACKGROUNDS != 1) {
			return;
		}
		int baseResourceId = layout.getBaseSoftBackgroundResourceId();
		if (baseResourceId == 0) {
			return;
		}
		int resourceId = resolveVariantResource(baseResourceId, topNotch, bottomTail);
		if (resourceId != 0) {
			layout.setSoftBackgroundVariantResource(resourceId, topNotch, bottomTail, false);
		}
	}

	public static void applyConnectionStateAnimated(BrickLayout layout, boolean topNotch, boolean bottomTail,
			boolean previousTopNotch, boolean previousBottomTail) {
		if (Constants.SOFT_BRICK_BACKGROUNDS != 1) {
			return;
		}
		int baseResourceId = layout.getBaseSoftBackgroundResourceId();
		if (baseResourceId == 0) {
			return;
		}
		int resourceId = resolveVariantResource(baseResourceId, topNotch, bottomTail);
		int previousResourceId = resolveVariantResource(baseResourceId, previousTopNotch, previousBottomTail);
		if (resourceId != 0 && previousResourceId != 0 && resourceId != previousResourceId) {
			layout.setSoftBackgroundTransition(resourceId, topNotch, bottomTail,
					previousResourceId, previousTopNotch, previousBottomTail);
		} else if (resourceId != 0) {
			layout.setSoftBackgroundVariantResource(resourceId, topNotch, bottomTail, false);
		}
	}
}
