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

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.PointF;
import android.net.Uri;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.Log;
import android.util.Pair;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.RadioButton;

import com.danvexteam.lunoscript_annotations.LunoClass;
import com.google.android.material.textfield.TextInputEditText;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.R;
import org.catrobat.catroid.cast.CastManager;
import org.catrobat.catroid.codeanalysis.AiProjectAssistant;
import org.catrobat.catroid.codeanalysis.AiSuggestionDialog;
import org.catrobat.catroid.common.LookData;
import org.catrobat.catroid.common.SoundInfo;
import org.catrobat.catroid.content.MyActivityManager;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Script;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.StartScript;
import org.catrobat.catroid.content.bricks.Brick;
import org.catrobat.catroid.content.bricks.PlaceAtBrick;
import org.catrobat.catroid.content.bricks.PointInDirectionBrick;
import org.catrobat.catroid.content.bricks.SetSizeToBrick;
import org.catrobat.catroid.content.bricks.VisualPlacementBrick;
import org.catrobat.catroid.formulaeditor.UserData;
import org.catrobat.catroid.formulaeditor.UserList;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.catrobat.catroid.io.StorageOperations;
import org.catrobat.catroid.io.asynctask.ProjectSaver;
import org.catrobat.catroid.soundrecorder.SoundRecorderActivity;
import org.catrobat.catroid.stage.StageActivity;
import org.catrobat.catroid.ui.animation.EditorMotion;
import org.catrobat.catroid.stage.TestResult;
import org.catrobat.catroid.ui.animation.DeckShuffleAnimator;
import org.catrobat.catroid.ui.controller.RecentBrickListManager;
import org.catrobat.catroid.ui.dialogs.CreateLookDialog;
import org.catrobat.catroid.ui.dialogs.CreateSoundDialog;
import org.catrobat.catroid.ui.fragment.AddBrickFragment;
import org.catrobat.catroid.ui.fragment.BrickCategoryFragment;
import org.catrobat.catroid.ui.fragment.FormulaEditorFragment;
import org.catrobat.catroid.ui.recyclerview.dialog.TextInputDialog;
import org.catrobat.catroid.ui.recyclerview.dialog.dialoginterface.NewItemInterface;
import org.catrobat.catroid.ui.recyclerview.dialog.textwatcher.DuplicateInputTextWatcher;
import org.catrobat.catroid.ui.recyclerview.fragment.CatblocksScriptFragment;
import org.catrobat.catroid.ui.recyclerview.fragment.DataListFragment;
import org.catrobat.catroid.ui.recyclerview.fragment.ListSelectorFragment;
import org.catrobat.catroid.ui.recyclerview.fragment.LookListFragment;
import org.catrobat.catroid.ui.recyclerview.fragment.RecyclerViewFragment;
import org.catrobat.catroid.ui.recyclerview.fragment.ScriptFragment;
import org.catrobat.catroid.ui.recyclerview.fragment.SoundListFragment;
import org.catrobat.catroid.ui.recyclerview.util.UniqueNameProvider;
import org.catrobat.catroid.ui.settingsfragments.SettingsFragment;
import org.catrobat.catroid.ui.workspace.WorkspaceLayout;
import org.catrobat.catroid.utils.MediaFormatValidator;
import org.catrobat.catroid.utils.SnackbarUtil;
import org.catrobat.catroid.utils.ToastUtil;
import org.catrobat.catroid.utils.Utils;

import org.catrobat.catroid.content.bricks.ImportScriptBrick;
import org.catrobat.catroid.neoscript.NeoScriptFile;
import org.catrobat.catroid.neoscript.NeoScriptImporter;
import org.catrobat.catroid.neoscript.NeoScriptSerializer;
import org.catrobat.catroid.visualplacement.VisualPlacementActivity;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import static org.catrobat.catroid.common.Constants.DEFAULT_IMAGE_EXTENSION;
import static org.catrobat.catroid.common.Constants.DEFAULT_SOUND_EXTENSION;
import static org.catrobat.catroid.common.Constants.IMAGE_DIRECTORY_NAME;
import static org.catrobat.catroid.common.Constants.JPEG_IMAGE_EXTENSION;
import static org.catrobat.catroid.common.Constants.MEDIA_LIBRARY_CACHE_DIRECTORY;
import static org.catrobat.catroid.common.Constants.SOUND_DIRECTORY_NAME;
import static org.catrobat.catroid.common.Constants.TMP_IMAGE_FILE_NAME;
import static org.catrobat.catroid.common.FlavoredConstants.LIBRARY_BACKGROUNDS_URL_LANDSCAPE;
import static org.catrobat.catroid.common.FlavoredConstants.LIBRARY_BACKGROUNDS_URL_PORTRAIT;
import static org.catrobat.catroid.common.FlavoredConstants.LIBRARY_LOOKS_URL;
import static org.catrobat.catroid.common.SharedPreferenceKeys.INDEXING_VARIABLE_PREFERENCE_KEY;
import static org.catrobat.catroid.stage.TestResult.TEST_RESULT_MESSAGE;
import static org.catrobat.catroid.ui.SpriteActivityOnTabSelectedListenerKt.addTabLayout;
import static org.catrobat.catroid.ui.SpriteActivityOnTabSelectedListenerKt.getTabPositionInSpriteActivity;
import static org.catrobat.catroid.ui.SpriteActivityOnTabSelectedListenerKt.isFragmentWithTablayout;
import static org.catrobat.catroid.ui.SpriteActivityOnTabSelectedListenerKt.loadFragment;
import static org.catrobat.catroid.ui.SpriteActivityOnTabSelectedListenerKt.removeTabLayout;
import static org.catrobat.catroid.ui.WebViewActivity.MEDIA_FILE_PATH;
import static org.catrobat.catroid.visualplacement.VisualPlacementActivity.CHANGED_COORDINATES;
import static org.catrobat.catroid.visualplacement.VisualPlacementActivity.HEIGHT_BUNDLE_ARGUMENT;
import static org.catrobat.catroid.visualplacement.VisualPlacementActivity.ROTATION_ANGLE_BUNDLE_ARGUMENT;
import static org.catrobat.catroid.visualplacement.VisualPlacementActivity.SIZE_PERCENT_BUNDLE_ARGUMENT;
import static org.catrobat.catroid.visualplacement.VisualPlacementActivity.WIDTH_BUNDLE_ARGUMENT;
import static org.catrobat.catroid.visualplacement.VisualPlacementActivity.X_COORDINATE_BUNDLE_ARGUMENT;
import static org.catrobat.catroid.visualplacement.VisualPlacementActivity.Y_COORDINATE_BUNDLE_ARGUMENT;

@LunoClass
public class SpriteActivity extends BaseActivity {

	public static final String TAG = SpriteActivity.class.getSimpleName();

	public static final int FRAGMENT_SCRIPTS = 0;
	public static final int FRAGMENT_LOOKS = 1;
	public static final int FRAGMENT_SOUNDS = 2;

	public static final int SPRITE_POCKET_PAINT = 0;
	public static final int SPRITE_LIBRARY = 1;
	public static final int SPRITE_FILE = 2;
	public static final int SPRITE_CAMERA = 3;

	public static final int BACKGROUND_POCKET_PAINT = 4;
	public static final int BACKGROUND_LIBRARY = 5;
	public static final int BACKGROUND_FILE = 6;
	public static final int BACKGROUND_CAMERA = 7;

	public static final int LOOK_POCKET_PAINT = 8;
	public static final int LOOK_LIBRARY = 9;
	public static final int LOOK_FILE = 10;
	public static final int LOOK_CAMERA = 11;

	public static final int SOUND_RECORD = 12;
	public static final int SOUND_LIBRARY = 13;
	public static final int SOUND_FILE = 14;

	public static final int REQUEST_CODE_VISUAL_PLACEMENT = 2019;
	public static final int EDIT_LOOK = 2020;
	public static final int REQUEST_NEO_SCRIPT_FILE = 2030;
	public static final int REQUEST_NEO_SCRIPT_IMPORT = 2031;
	public static final int REQUEST_NEO_SCRIPT_FILE_ASSIGN = 2032;

	public static final String EXTRA_FRAGMENT_POSITION = "fragmentPosition";
	public static final String EXTRA_FORCE_LEGACY_EDITOR = "force_legacy_editor";
	public static final String EXTRA_BRICK_HASH = "BRICK_HASH";

	public static final String EXTRA_X_TRANSFORM = "X";
	public static final String EXTRA_Y_TRANSFORM = "Y";
	public static final String EXTRA_ROTATION = "ROTATION";
	public static final String EXTRA_TEXT = "TEXT";
	public static final String EXTRA_TEXT_COLOR = "TEXT_COLOR";
	public static final String EXTRA_TEXT_SIZE = "TEXT_SIZE";
	public static final String EXTRA_TEXT_ALIGNMENT = "TEXT_ALIGNMENT";

	private NewItemInterface<Sprite> onNewSpriteListener;
	private NewItemInterface<LookData> onNewLookListener;
	private NewItemInterface<SoundInfo> onNewSoundListener;

	private ProjectManager projectManager;
	private Project currentProject;
	private Sprite currentSprite;
	private Scene currentScene;
	private LookData currentLookData;
	private String generatedVariableName;

	private boolean isUndoMenuItemVisible = false;

    private WorkspaceLayout workspaceLayout;
    private boolean deckShuffleExiting;
    private float tabSwipeDownX;
    private float tabSwipeDownY;
    private boolean tabSwipeEligible;
    private boolean tabSwipeDragging;
    private int tabSwipePosition = -1;

	@Override
	public boolean dispatchTouchEvent(MotionEvent event) {
		float density = getResources().getDisplayMetrics().density;
		switch (event.getActionMasked()) {
			case MotionEvent.ACTION_DOWN:
				tabSwipeDownX = event.getX();
				tabSwipeDownY = event.getY();
				tabSwipeDragging = false;
				tabSwipePosition = currentTabPosition();
				tabSwipeEligible = tabSwipePosition >= 0 && isFreeSpaceForTabSwipe(event);
				break;
			case MotionEvent.ACTION_MOVE:
				if (!tabSwipeEligible) {
					break;
				}
				float dx = event.getX() - tabSwipeDownX;
				float dy = event.getY() - tabSwipeDownY;
				if (!tabSwipeDragging) {
					float slop = 12f * density;
					if (Math.abs(dy) > slop && Math.abs(dy) >= Math.abs(dx)) {
						tabSwipeEligible = false;
						break;
					}
					if (Math.abs(dx) <= slop || Math.abs(dx) <= Math.abs(dy) * 1.5f) {
						break;
					}
					tabSwipeDragging = true;
					MotionEvent cancel = MotionEvent.obtain(event);
					cancel.setAction(MotionEvent.ACTION_CANCEL);
					super.dispatchTouchEvent(cancel);
					cancel.recycle();
				}
				applyTabSwipeDrag(dx);
				return true;
			case MotionEvent.ACTION_UP:
			case MotionEvent.ACTION_CANCEL:
				if (tabSwipeDragging) {
					float dragX = event.getX() - tabSwipeDownX;
					int direction = dragX < 0 ? 1 : -1;
					float threshold = 72f * density;
					View container = findViewById(R.id.fragment_container);
					tabSwipeDragging = false;
					tabSwipeEligible = false;
					if (event.getActionMasked() == MotionEvent.ACTION_UP
							&& Math.abs(dragX) >= threshold
							&& isValidTabSwipeDirection(direction)) {
						if (container != null) {
							container.animate().cancel();
							container.setTranslationX(0f);
						}
						switchTabBySwipe(direction);
					} else if (container != null) {
						container.animate().cancel();
						EditorMotion motion = EditorMotion.from(this);
						if (motion == EditorMotion.OFF) {
							container.setTranslationX(0f);
							return true;
						}
						container.animate()
								.translationX(0f)
								.setDuration(motion.duration(220L))
								.setInterpolator(new android.view.animation.DecelerateInterpolator())
								.start();
					}
					return true;
				}
				tabSwipeEligible = false;
				break;
			default:
				break;
		}
		return super.dispatchTouchEvent(event);
	}

	private int currentTabPosition() {
		if (workspaceLayout != null && workspaceLayout.getVisibility() == View.VISIBLE) {
			return -1;
		}
		Fragment current = getCurrentFragment();
		if (current instanceof ScriptFragment) {
			if (((ScriptFragment) current).isCurrentlyMoving()) {
				return -1;
			}
			return FRAGMENT_SCRIPTS;
		}
		if (current instanceof CatblocksScriptFragment) {
			return FRAGMENT_SCRIPTS;
		}
		if (current instanceof LookListFragment) {
			return FRAGMENT_LOOKS;
		}
		if (current instanceof SoundListFragment) {
			return FRAGMENT_SOUNDS;
		}
		return -1;
	}

	private boolean isValidTabSwipeDirection(int direction) {
		int next = tabSwipePosition + direction;
		return next >= FRAGMENT_SCRIPTS && next <= FRAGMENT_SOUNDS;
	}

	private void applyTabSwipeDrag(float dx) {
		View container = findViewById(R.id.fragment_container);
		if (container == null) {
			return;
		}
		container.animate().cancel();
		int direction = dx < 0 ? 1 : -1;
		float shown = isValidTabSwipeDirection(direction) ? dx : dx * 0.35f;
		container.setTranslationX(shown);
	}

	private boolean isFreeSpaceForTabSwipe(MotionEvent event) {
		View container = findViewById(R.id.fragment_container);
		if (container == null || container.getVisibility() != View.VISIBLE
				|| !isPointInsideView(container, event.getX(), event.getY())) {
			return false;
		}
		int[] bottomButtons = {R.id.button_play, R.id.button_add};
		for (int buttonId : bottomButtons) {
			View button = findViewById(buttonId);
			if (button != null && button.getVisibility() == View.VISIBLE
					&& isPointInsideView(button, event.getX(), event.getY())) {
				return false;
			}
		}
		return !isPointOnInteractiveView(container, event.getX(), event.getY(), true);
	}

	private boolean isPointInsideView(View view, float x, float y) {
		int[] location = new int[2];
		view.getLocationInWindow(location);
		return x >= location[0] && x < location[0] + view.getWidth()
				&& y >= location[1] && y < location[1] + view.getHeight();
	}

	private boolean isPointOnInteractiveView(View view, float x, float y, boolean isRoot) {
		if (view.getVisibility() != View.VISIBLE
				|| !isPointInsideView(view, x, y)) {
			return false;
		}
		String className = view.getClass().getName();
		boolean isList = view instanceof android.widget.AbsListView
				|| className.contains("RecyclerView");
		if (!isRoot && !isList
				&& (view.isClickable() || view.isLongClickable()
				|| className.contains("Brick")
				|| className.contains("CardView"))) {
			return true;
		}
		if (view instanceof ViewGroup) {
			ViewGroup group = (ViewGroup) view;
			for (int i = group.getChildCount() - 1; i >= 0; i--) {
				if (isPointOnInteractiveView(group.getChildAt(i), x, y, false)) {
					return true;
				}
			}
		}
		return false;
	}

	private boolean switchTabBySwipe(int direction) {
		if (workspaceLayout != null && workspaceLayout.getVisibility() == View.VISIBLE) {
			return false;
		}
		Fragment current = getCurrentFragment();
		int position;
		if (current instanceof ScriptFragment || current instanceof CatblocksScriptFragment) {
			position = FRAGMENT_SCRIPTS;
		} else if (current instanceof LookListFragment) {
			position = FRAGMENT_LOOKS;
		} else if (current instanceof SoundListFragment) {
			position = FRAGMENT_SOUNDS;
		} else {
			return false;
		}
		if (current instanceof ScriptFragment
				&& ((ScriptFragment) current).isCurrentlyMoving()) {
			return false;
		}
		int next = position + direction;
		if (next < FRAGMENT_SCRIPTS || next > FRAGMENT_SOUNDS) {
			return false;
		}
		com.google.android.material.tabs.TabLayout tabLayout = findViewById(R.id.tab_layout);
		if (tabLayout == null || tabLayout.getTabAt(next) == null) {
			return false;
		}
		tabLayout.getTabAt(next).select();
		return true;
	}

	@Override
	public void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);

		if (isFinishing()) {
			return;
		}

		projectManager = ProjectManager.getInstance();
		currentProject = projectManager.getCurrentProject();
		currentSprite = projectManager.getCurrentSprite();
		currentScene = projectManager.getCurrentlyEditedScene();


		setContentView(R.layout.activity_sprite);

        workspaceLayout = findViewById(R.id.workspace_layout);

        boolean isFreeWindowModeEnabled = PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean("pref_free_window_mode", false);

        if (isFreeWindowModeEnabled) {
            findViewById(R.id.fragment_container).setVisibility(View.GONE);
            findViewById(R.id.bottom_bar).setVisibility(View.VISIBLE);
            findViewById(R.id.fragment_container).setVisibility(View.GONE);

            View toolbar = findViewById(R.id.toolbar);
            if (toolbar != null) {
                toolbar.setVisibility(View.GONE);
            }

            if (getSupportActionBar() != null) {
                getSupportActionBar().hide();
            }

            workspaceLayout.setVisibility(View.VISIBLE);

            java.util.Map<String, kotlin.Pair<String, kotlin.jvm.functions.Function0<Fragment>>> creators = new java.util.HashMap<>();
            creators.put(ScriptFragment.TAG, new kotlin.Pair<>("Скрипты", ScriptFragment::new));
            creators.put(LookListFragment.TAG, new kotlin.Pair<>("Образы", LookListFragment::new));
            creators.put(SoundListFragment.TAG, new kotlin.Pair<>("Звуки", SoundListFragment::new));

            workspaceLayout.restoreLayoutState(creators);
            RecyclerViewFragment.consumePendingDeckShuffleIn();
        } else {
            workspaceLayout.setVisibility(View.GONE);
            setSupportActionBar(findViewById(R.id.toolbar));
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(createActionBarTitle());

            if (RecentBrickListManager.getInstance().getRecentBricks(true).size() == 0) {
                RecentBrickListManager.getInstance().loadRecentBricks();
            }

            int fragmentPosition = FRAGMENT_SCRIPTS;

            Bundle bundle = getIntent().getExtras();
            if (bundle != null) {
                fragmentPosition = bundle.getInt(EXTRA_FRAGMENT_POSITION, FRAGMENT_SCRIPTS);
            }
            loadFragment(this, fragmentPosition);
            addTabLayout(this, fragmentPosition);
            animateDeckShuffleInIfPending();
        }
		MyActivityManager.Companion.setSprite_activity(this);
	}

	public String createActionBarTitle() {
		if (currentProject != null && currentProject.getSceneList() != null && currentProject.getSceneList().size() == 1) {
			return currentSprite.getName();
		} else {
			return currentScene.getName() + ": " + currentSprite.getName();
		}
	}

	Fragment getCurrentFragment() {
		return getSupportFragmentManager().findFragmentById(R.id.fragment_container);
	}

	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		getMenuInflater().inflate(R.menu.menu_script_activity, menu);
		setOptionsMenu(menu);
		return super.onCreateOptionsMenu(menu);
	}

	public void showUndo(boolean visible) {
		if (getOptionsMenu() != null) {
			getOptionsMenu().findItem(R.id.menu_undo).setVisible(visible);
			if (visible) {
				ProjectManager.getInstance().changedProject(currentProject.getName());
			}
		}
	}

	public void checkForChange() {
		if (getOptionsMenu() != null) {
			if (getOptionsMenu().findItem(R.id.menu_undo).isVisible()) {
				ProjectManager.getInstance().changedProject(currentProject.getName());
			} else {
				ProjectManager.getInstance().resetChangedFlag(currentProject);
			}
		}
	}

	public void setUndoMenuItemVisibility(boolean isVisible) {
		isUndoMenuItemVisible = isVisible;
	}

	@Override
	public boolean onPrepareOptionsMenu(Menu menu) {
		if (getCurrentFragment() instanceof ScriptFragment) {
			menu.findItem(R.id.comment_in_out).setVisible(true);
			showUndo(isUndoMenuItemVisible);
		} else if (getCurrentFragment() instanceof LookListFragment) {
			showUndo(isUndoMenuItemVisible);
		}
		return super.onPrepareOptionsMenu(menu);
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		boolean isDragAndDropActiveInFragment = getCurrentFragment() instanceof ScriptFragment
				&& ((ScriptFragment) getCurrentFragment()).isCurrentlyMoving();

		if (item.getItemId() == android.R.id.home && isDragAndDropActiveInFragment) {
			((ScriptFragment) getCurrentFragment()).highlightMovingItem();
			return true;
		}

		if (item.getItemId() == android.R.id.home) {
			onBackPressed();
			return true;
		}

		if (item.getItemId() == R.id.menu_undo && getCurrentFragment() instanceof LookListFragment) {
			setUndoMenuItemVisibility(false);
			showUndo(isUndoMenuItemVisible);
			Fragment fragment = getCurrentFragment();
			if (fragment instanceof LookListFragment && !((LookListFragment) fragment).undo() && currentLookData != null) {
				((LookListFragment) fragment).deleteItem(currentLookData);
				currentLookData.dispose();
				currentLookData = null;
			}
			return true;
		}

		return super.onOptionsItemSelected(item);
	}

	@Override
	protected void onPause() {
		super.onPause();

        if (workspaceLayout != null && workspaceLayout.getVisibility() == View.VISIBLE) {
            workspaceLayout.saveLayoutState();
        }

		saveProject();
		RecentBrickListManager.getInstance().saveRecentBrickList();
	}

	@Override
	public void onBackPressed() {
		if (deckShuffleExiting) {
			return;
		}
		Fragment currentFragment = getCurrentFragment();

		if (currentFragment instanceof ScriptFragment) {
			if (((ScriptFragment) currentFragment).isCurrentlyMoving()) {
				((ScriptFragment) currentFragment).cancelMove();
				return;
			}
		}

        if (workspaceLayout != null && workspaceLayout.getVisibility() == View.VISIBLE) {
            if (workspaceLayout.handleBackPressed()) {
                return;
            }
        }

		saveProject();

		if (currentFragment instanceof ScriptFragment) {
			if (((ScriptFragment) currentFragment).isFinderOpen()) {
				((ScriptFragment) currentFragment).closeFinder();
				return;
			}
			if (((ScriptFragment) currentFragment).isCurrentlyHighlighted()) {
				((ScriptFragment) currentFragment).cancelHighlighting();
				return;
			}
		} else if (currentFragment instanceof FormulaEditorFragment) {
			((FormulaEditorFragment) currentFragment).exitFormulaEditorFragment();
			return;
		} else if (getSupportFragmentManager().getBackStackEntryCount() > 0) {

			if (currentFragment instanceof BrickCategoryFragment) {
				SnackbarUtil.showHintSnackbar(this, R.string.hint_scripts);
				((BrickCategoryFragment) currentFragment).animateExit(null, () -> {
					if (!isFinishing() && !isDestroyed()) {
						getSupportFragmentManager().popBackStackImmediate();
					}
					return kotlin.Unit.INSTANCE;
				});
				return;
			} else if (currentFragment instanceof AddBrickFragment) {
				SnackbarUtil.showHintSnackbar(this, R.string.hint_category);
			}

			getSupportFragmentManager().popBackStackImmediate();
			Fragment categoryFragment = getSupportFragmentManager()
					.findFragmentByTag(BrickCategoryFragment.BRICK_CATEGORY_FRAGMENT_TAG);
			if (categoryFragment instanceof BrickCategoryFragment) {
				((BrickCategoryFragment) categoryFragment).restoreAfterReturn();
			}
			return;
		}
		ViewGroup deckList = null;
		if (workspaceLayout == null || workspaceLayout.getVisibility() != View.VISIBLE) {
			deckList = findDeckShuffleContainer(currentFragment == null ? null : currentFragment.getView());
		}
		if (deckList == null || deckList.getWidth() == 0 || deckList.getChildCount() == 0) {
			if (deckList != null) {
				RecyclerViewFragment.markPendingDeckShuffleIn(RecyclerViewFragment.DECK_SHUFFLE_TARGET_SPRITE, -1);
			}
			super.onBackPressed();
			return;
		}
		deckShuffleExiting = true;
		RecyclerViewFragment.markPendingDeckShuffleIn(RecyclerViewFragment.DECK_SHUFFLE_TARGET_SPRITE, -1);
		PointF anchor = new PointF(deckList.getWidth() / 2f, deckList.getHeight() / 2f);
		new DeckShuffleAnimator(deckList).animateOut(anchor, () -> {
			if (!isFinishing() && !isDestroyed()) {
				SpriteActivity.super.onBackPressed();
			}
			return kotlin.Unit.INSTANCE;
		});
	}

	private void animateDeckShuffleInIfPending() {
		if (!RecyclerViewFragment.consumePendingDeckShuffleIn()) {
			return;
		}
		View container = findViewById(R.id.fragment_container);
		if (container == null) {
			return;
		}
		container.post(() -> tryDeckShuffleIn(container, 3));
	}

	private void tryDeckShuffleIn(View container, int retriesLeft) {
		if (isFinishing() || isDestroyed()) {
			return;
		}
		Fragment currentFragment = getCurrentFragment();
		ViewGroup deckList = findDeckShuffleContainer(
				currentFragment == null ? null : currentFragment.getView());
		if (deckList == null || deckList.getWidth() == 0 || deckList.getChildCount() == 0) {
			if (retriesLeft > 0) {
				container.postDelayed(() -> tryDeckShuffleIn(container, retriesLeft - 1), 60);
			}
			return;
		}
		PointF anchor = new PointF(deckList.getWidth() / 2f, deckList.getHeight() / 2f);
		new DeckShuffleAnimator(deckList).animateIn(anchor, () -> kotlin.Unit.INSTANCE);
	}

	private ViewGroup findDeckShuffleContainer(View view) {
		if (view instanceof androidx.recyclerview.widget.RecyclerView
				|| view instanceof android.widget.AbsListView) {
			return (ViewGroup) view;
		}
		if (view instanceof ViewGroup) {
			ViewGroup group = (ViewGroup) view;
			for (int i = 0; i < group.getChildCount(); i++) {
				ViewGroup found = findDeckShuffleContainer(group.getChildAt(i));
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	private long lastProjectSaveElapsedMs = 0L;
	private static final long PROJECT_SAVE_DEBOUNCE_MS = 800L;

	private void saveProject() {
		long now = android.os.SystemClock.elapsedRealtime();
		if (now - lastProjectSaveElapsedMs < PROJECT_SAVE_DEBOUNCE_MS) {
			return;
		}
		lastProjectSaveElapsedMs = now;
		currentProject = ProjectManager.getInstance().getCurrentProject();
		new ProjectSaver(currentProject, getApplicationContext()).saveProjectAsync();
		org.catrobat.catroid.collab.SyncWorker.INSTANCE.markDirty();
	}

	private Bundle visualPlacementResult = null;

	@Override
	public void onActivityResult(int requestCode, int resultCode, Intent data) {
		super.onActivityResult(requestCode, resultCode, data);

		if (resultCode == TestResult.STAGE_ACTIVITY_TEST_SUCCESS
				|| resultCode == TestResult.STAGE_ACTIVITY_TEST_FAIL) {
			String message = data.getStringExtra(TEST_RESULT_MESSAGE);
			ToastUtil.showError(this, message);
			ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
			ClipData testResult = ClipData.newPlainText("TestResult",
					ProjectManager.getInstance().getCurrentProject().getName() + "\n" + message);
			clipboard.setPrimaryClip(testResult);
		}

		if (requestCode == StageActivity.REQUEST_START_STAGE) {
			if (org.catrobat.catroid.content.RuntimeMutationTracker.INSTANCE.getNeedsReload()) {
				reloadProjectFromDisk();
			}
			return;
		}

		if (resultCode != RESULT_OK) {
			if (SettingsFragment.isCastSharedPreferenceEnabled(this)
					&& projectManager.getCurrentProject() != null
					&& projectManager.getCurrentProject().isCastProject()
					&& !CastManager.getInstance().isConnected()) {

				CastManager.getInstance().openDeviceSelectorOrDisconnectDialog(this);
			}
			return;
		}

		Uri uri;

		switch (requestCode) {
			case SPRITE_POCKET_PAINT:
				uri = new ImportFromPocketPaintLauncher(this).getPocketPaintCacheUri();
				addSpriteFromUri(uri);
				break;
			case SPRITE_LIBRARY:
				uri = Uri.fromFile(new File(data.getStringExtra(MEDIA_FILE_PATH)));
				addSpriteFromUri(uri);
				break;
			case SPRITE_FILE:
				uri = data.getData();
				addSpriteFromUri(uri, JPEG_IMAGE_EXTENSION);
				break;
			case SPRITE_CAMERA:
				uri = new ImportFromCameraLauncher(this).getCacheCameraUri();
				addSpriteFromUri(uri, JPEG_IMAGE_EXTENSION);
				break;
			case BACKGROUND_POCKET_PAINT:
				uri = new ImportFromPocketPaintLauncher(this).getPocketPaintCacheUri();
				addBackgroundFromUri(uri);
				break;
			case BACKGROUND_LIBRARY:
				uri = Uri.fromFile(new File(data.getStringExtra(MEDIA_FILE_PATH)));
				addBackgroundFromUri(uri);
				break;
			case BACKGROUND_FILE:
				uri = data.getData();
				addBackgroundFromUri(uri, JPEG_IMAGE_EXTENSION);
				break;
			case BACKGROUND_CAMERA:
				uri = new ImportFromCameraLauncher(this).getCacheCameraUri();
				addBackgroundFromUri(uri, JPEG_IMAGE_EXTENSION);
				break;
			case LOOK_POCKET_PAINT:
				uri = new ImportFromPocketPaintLauncher(this).getPocketPaintCacheUri();
				addLookFromUri(uri);
				setUndoMenuItemVisibility(true);
				break;
			case LOOK_LIBRARY:
				uri = Uri.fromFile(new File(data.getStringExtra(MEDIA_FILE_PATH)));
				addLookFromUri(uri);
				setUndoMenuItemVisibility(true);
				break;
			case LOOK_FILE:
				uri = data.getData();
				addLookFromUri(uri, JPEG_IMAGE_EXTENSION);
				setUndoMenuItemVisibility(true);
				break;
			case LOOK_CAMERA:
				uri = new ImportFromCameraLauncher(this).getCacheCameraUri();
				addLookFromUri(uri, JPEG_IMAGE_EXTENSION);
				setUndoMenuItemVisibility(true);
				break;
			case SOUND_RECORD:
			case SOUND_FILE:
				uri = data.getData();
				addSoundFromUri(uri);
				break;
			case SOUND_LIBRARY:
				uri = Uri.fromFile(new File(data.getStringExtra(MEDIA_FILE_PATH)));
				addSoundFromUri(uri);
				break;
			case REQUEST_CODE_VISUAL_PLACEMENT:
				visualPlacementResult = data.getExtras();
				if (visualPlacementResult != null) {
					int brickHash = visualPlacementResult.getInt(EXTRA_BRICK_HASH, -1);
					if (brickHash != -1) {
						updateBrickFromVisualPlacement(visualPlacementResult);
					}
				}
				break;
			case EDIT_LOOK:
				if (resultCode == RESULT_OK) {
					reloadProjectFromDisk();
				}
				break;
			case REQUEST_NEO_SCRIPT_FILE:
				if (resultCode == RESULT_OK && data != null && data.getData() != null) {
					try {
						getContentResolver().takePersistableUriPermission(data.getData(),
								Intent.FLAG_GRANT_READ_URI_PERMISSION);
					} catch (Exception ignored) {
					}
					ImportScriptBrick.onFilePicked(data.getData());
				}
				break;
			case REQUEST_NEO_SCRIPT_FILE_ASSIGN:
				if (resultCode == RESULT_OK && data != null && data.getData() != null) {
					try {
						getContentResolver().takePersistableUriPermission(data.getData(),
								Intent.FLAG_GRANT_READ_URI_PERMISSION);
					} catch (Exception ignored) {
					}
					org.catrobat.catroid.content.bricks.AssignScriptsBrick.onFilePicked(data.getData());
				}
				break;
			case REQUEST_NEO_SCRIPT_IMPORT:
				if (resultCode == RESULT_OK && data != null && data.getData() != null) {
					importNeoScriptModule(data.getData());
				}
				break;
		}
	}

	private void updateBrickFromVisualPlacement(Bundle extras) {
		if (extras == null) {
			return;
		}

		int xCoordinate = extras.getInt(X_COORDINATE_BUNDLE_ARGUMENT);
		int yCoordinate = extras.getInt(Y_COORDINATE_BUNDLE_ARGUMENT);
		float rotation = extras.getFloat(ROTATION_ANGLE_BUNDLE_ARGUMENT);
		float size = extras.getFloat(SIZE_PERCENT_BUNDLE_ARGUMENT);
		int brickHash = extras.getInt(EXTRA_BRICK_HASH);

		Fragment fragment = getCurrentFragment();
		Brick brick = null;

		if (fragment instanceof ScriptFragment) {
			brick = ((ScriptFragment) fragment).findBrickByHash(brickHash);
		} else if (fragment instanceof FormulaEditorFragment) {
			brick = ((FormulaEditorFragment) fragment).getFormulaBrick();
		}

		if (brick instanceof VisualPlacementBrick) {
			VisualPlacementBrick visualBrick = (VisualPlacementBrick) brick;
			Script parentScript = visualBrick.getScript();

			visualBrick.setCoordinates(xCoordinate, yCoordinate);

			Sprite currentSprite = ProjectManager.getInstance().getCurrentSprite();
			boolean isNotBackground = !currentSprite.equals(currentScene.getBackgroundSprite());
			boolean insertHelperBricks = isNotBackground
					&& visualBrick.shouldInsertHelperBricks()
					&& !(visualBrick instanceof org.catrobat.catroid.content.bricks.GridBrick);

			if (insertHelperBricks) {
				boolean hasDirectionBrick = false;
				boolean hasSizeBrick = false;

				for (Brick b : parentScript.getBrickList()) {
					if (b instanceof PointInDirectionBrick) {
						hasDirectionBrick = true;
					}
					if (b instanceof SetSizeToBrick) {
						hasSizeBrick = true;
					}
				}

				int insertionPoint = parentScript.getBrickList().indexOf(visualBrick) + 1;

				if (!hasDirectionBrick) {
					parentScript.addBrick(insertionPoint++, new PointInDirectionBrick(
							VisualPlacementActivity.getSpriteDirectionFromVisualPlacement(rotation)));
				}

				if (!hasSizeBrick) {
					parentScript.addBrick(insertionPoint, new SetSizeToBrick(size));
				}
			}

			if (fragment instanceof ScriptFragment) {
				((ScriptFragment) fragment).notifyDataSetChanged();
			} else if (fragment instanceof FormulaEditorFragment) {
				((FormulaEditorFragment) fragment).updateFragmentAfterVisualPlacement();
			}
		}

		setUndoMenuItemVisibility(extras.getBoolean(CHANGED_COORDINATES));
	}

	private void importNeoScriptModule(Uri uri) {
		Fragment fragment = getCurrentFragment();
		if (!(fragment instanceof ScriptFragment)) {
			return;
		}
		ScriptFragment scriptFragment = (ScriptFragment) fragment;
		Project project = ProjectManager.getInstance().getCurrentProject();
		Sprite sprite = ProjectManager.getInstance().getCurrentSprite();
		try {
			try {
				getContentResolver().takePersistableUriPermission(uri,
						Intent.FLAG_GRANT_READ_URI_PERMISSION);
			} catch (Exception ignored) {
			}
			String xml = readUriToString(uri);
			NeoScriptFile neoScriptFile = NeoScriptSerializer.deserializeFromString(xml);
			if (!scriptFragment.copyProjectForUndoOption()) {
				return;
			}
			NeoScriptImporter.importScripts(neoScriptFile, project, sprite, true);
			scriptFragment.showUndo(true);
			scriptFragment.refreshScripts();
			ToastUtil.showSuccess(this, getString(R.string.import_script_success));
		} catch (Exception e) {
			String message = e.getMessage();
			ToastUtil.showError(this,
					getString(R.string.import_script_failed, message != null ? message : ""));
		}
	}

	private String readUriToString(Uri uri) throws Exception {
		StringBuilder builder = new StringBuilder();
		try (InputStream stream = getContentResolver().openInputStream(uri)) {
			BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"));
			String line;
			while ((line = reader.readLine()) != null) {
				builder.append(line).append('\n');
			}
		}
		return builder.toString();
	}

	public void registerOnNewSpriteListener(NewItemInterface<Sprite> listener) {
		onNewSpriteListener = listener;
	}

	public void registerOnNewLookListener(NewItemInterface<LookData> listener) {
		onNewLookListener = listener;
	}

	public void registerOnNewSoundListener(NewItemInterface<SoundInfo> listener) {
		onNewSoundListener = listener;
	}

	private void addSpriteFromUri(final Uri uri) {
		addSpriteFromUri(uri, DEFAULT_IMAGE_EXTENSION);
	}

	private void addSpriteFromUri(final Uri uri, String imageExtension) {
		if (!MediaFormatValidator.isValidImage(this, uri)) {
			ToastUtil.showError(this, R.string.wrong_format);
			return;
		}
		final Bundle placementData = visualPlacementResult;
		visualPlacementResult = null;
		String resolvedName;
		String resolvedFileName = StorageOperations.resolveFileName(getContentResolver(), uri);

		final String lookDataName;
		final String lookFileName;

		boolean useDefaultSpriteName = resolvedFileName == null
				|| StorageOperations.getSanitizedFileName(resolvedFileName).equals(TMP_IMAGE_FILE_NAME);

		if (useDefaultSpriteName) {
			resolvedName = getString(R.string.default_sprite_name);
			lookFileName = resolvedName + imageExtension;
		} else {
			resolvedName = StorageOperations.getSanitizedFileName(resolvedFileName);
			lookFileName = resolvedFileName;
		}

		lookDataName = new UniqueNameProvider().getUniqueNameInNameables(resolvedName, currentScene.getSpriteList());

		TextInputDialog.Builder builder = new TextInputDialog.Builder(this);

		builder.setHint(getString(R.string.sprite_name_label))
				.setText(lookDataName)
				.setTextWatcher(new DuplicateInputTextWatcher<>(currentScene.getSpriteList()))
				.setPositiveButton(getString(R.string.ok), (TextInputDialog.OnClickListener) (dialog, textInput) -> {
					Sprite sprite = new Sprite(textInput);
					currentScene.addSprite(sprite);

					StartScript startScript = new StartScript();
					sprite.addScript(startScript);

					if (placementData != null) {
						int x = placementData.getInt(X_COORDINATE_BUNDLE_ARGUMENT);
						int y = placementData.getInt(Y_COORDINATE_BUNDLE_ARGUMENT);
						float rotation = placementData.getFloat(ROTATION_ANGLE_BUNDLE_ARGUMENT);
						float size = placementData.getFloat(SIZE_PERCENT_BUNDLE_ARGUMENT);

						startScript.addBrick(new PointInDirectionBrick(
								VisualPlacementActivity.getSpriteDirectionFromVisualPlacement(rotation)));
						startScript.addBrick(new SetSizeToBrick(size));
						startScript.addBrick(new PlaceAtBrick(x, y));
					} else {
						startScript.addBrick(new PlaceAtBrick(0, 0));
					}

					try {
						File imageDirectory = new File(currentScene.getDirectory(), IMAGE_DIRECTORY_NAME);
						File file = StorageOperations.copyUriToDir(getContentResolver(), uri, imageDirectory, lookFileName);
						Utils.removeExifData(imageDirectory, lookFileName);
						LookData lookData = new LookData(textInput, file);
						sprite.getLookList().add(lookData);
						lookData.getCollisionInformation().calculate();
					} catch (IOException e) {
						Log.e(TAG, Log.getStackTraceString(e));
					}

					if (onNewSpriteListener != null) {
						onNewSpriteListener.addItem(sprite);
						Fragment currentFragment = getCurrentFragment();
						if (currentFragment instanceof ScriptFragment) {
							((ScriptFragment) currentFragment).notifyDataSetChanged();
						}
					}
				});

		builder.setTitle(R.string.new_sprite_dialog_title)
				.setNegativeButton(R.string.cancel, (dialog, which) -> {
					try {
						if (MEDIA_LIBRARY_CACHE_DIRECTORY.exists()) {
							StorageOperations.deleteDir(MEDIA_LIBRARY_CACHE_DIRECTORY);
						}
					} catch (IOException e) {
						Log.e(TAG, Log.getStackTraceString(e));
					}
				})
				.show();
	}

	private void addBackgroundFromUri(Uri uri) {
		addBackgroundFromUri(uri, DEFAULT_IMAGE_EXTENSION);
	}

	private void addBackgroundFromUri(Uri uri, String imageExtension) {
		if (!MediaFormatValidator.isValidImage(this, uri)) {
			ToastUtil.showError(this, R.string.wrong_format);
			return;
		}
		String resolvedFileName = StorageOperations.resolveFileName(getContentResolver(), uri);
		String lookDataName;
		String lookFileName;

		boolean useSpriteName = resolvedFileName == null
				|| StorageOperations.getSanitizedFileName(resolvedFileName).equals(TMP_IMAGE_FILE_NAME);

		if (useSpriteName) {
			lookDataName = currentSprite.getName();
			lookFileName = lookDataName + imageExtension;
		} else {
			lookDataName = StorageOperations.getSanitizedFileName(resolvedFileName);
			lookFileName = resolvedFileName;
		}

		lookDataName = new UniqueNameProvider().getUniqueNameInNameables(lookDataName, currentSprite.getLookList());

		try {
			File imageDirectory = new File(currentScene.getDirectory(), IMAGE_DIRECTORY_NAME);
			File file = StorageOperations.copyUriToDir(getContentResolver(), uri, imageDirectory,
					lookFileName);
			Utils.removeExifData(imageDirectory, lookFileName);
			LookData look = new LookData(lookDataName, file);
			currentSprite.getLookList().add(look);
			look.getCollisionInformation().calculate();
			if (onNewLookListener != null) {
				onNewLookListener.addItem(look);
			}
		} catch (IOException e) {
			Log.e(TAG, Log.getStackTraceString(e));
		}
	}

	private void addLookFromUri(Uri uri) {
		addLookFromUri(uri, DEFAULT_IMAGE_EXTENSION);
	}

	private void addLookFromUri(Uri uri, String imageExtension) {
		if (!MediaFormatValidator.isValidImage(this, uri)) {
			ToastUtil.showError(this, R.string.wrong_format);
			return;
		}
		String resolvedFileName = StorageOperations.resolveFileName(getContentResolver(), uri);
		String lookDataName;
		String lookFileName;

		boolean useSpriteName = resolvedFileName == null
				|| StorageOperations.getSanitizedFileName(resolvedFileName).equals(TMP_IMAGE_FILE_NAME);

		if (useSpriteName) {
			lookDataName = currentSprite.getName();
			lookFileName = lookDataName + imageExtension;
		} else {
			lookDataName = StorageOperations.getSanitizedFileName(resolvedFileName);
			lookFileName = resolvedFileName;
		}

		lookDataName = new UniqueNameProvider().getUniqueNameInNameables(lookDataName, currentSprite.getLookList());

		try {
			File imageDirectory = new File(currentScene.getDirectory(), IMAGE_DIRECTORY_NAME);
			File file = StorageOperations.copyUriToDir(getContentResolver(), uri, imageDirectory, lookFileName);
			Utils.removeExifData(imageDirectory, lookFileName);
			LookData look = new LookData(lookDataName, file);
			this.currentLookData = look;
			currentSprite.getLookList().add(look);
			look.getCollisionInformation().calculate();
			if (onNewLookListener != null) {
				onNewLookListener.addItem(look);
			}
		} catch (IOException e) {
			Log.e(TAG, Log.getStackTraceString(e));
		}
	}

	private void addSoundFromUri(Uri uri) {
		if (!MediaFormatValidator.isValidSound(this, uri)) {
			ToastUtil.showError(this, R.string.wrong_format);
			return;
		}
		String resolvedFileName = StorageOperations.resolveFileName(getContentResolver(), uri);
		String soundInfoName;
		String soundFileName;

		boolean useSpriteName = resolvedFileName == null;

		if (useSpriteName) {
			soundInfoName = currentSprite.getName();
			soundFileName = soundInfoName + DEFAULT_SOUND_EXTENSION;
		} else {
			soundInfoName = StorageOperations.getSanitizedFileName(resolvedFileName);
			soundFileName = resolvedFileName;
		}

		soundInfoName = new UniqueNameProvider().getUniqueNameInNameables(soundInfoName, currentSprite.getSoundList());

		try {
			File soundDirectory = new File(currentScene.getDirectory(), SOUND_DIRECTORY_NAME);

			File file = StorageOperations.copyUriToDir(getContentResolver(), uri, soundDirectory, soundFileName);
			SoundInfo sound = new SoundInfo(soundInfoName, file);
			currentSprite.getSoundList().add(sound);
			if (onNewSoundListener != null) {
				onNewSoundListener.addItem(sound);
			}
		} catch (IOException e) {
			Log.e(TAG, Log.getStackTraceString(e));
		}
	}

	@Override
	protected void onDestroy() {
		MyActivityManager.Companion.clearActivity(this);
		super.onDestroy();
	}

	public void handleAddButton(View view) {
        if (workspaceLayout != null && workspaceLayout.getVisibility() == View.VISIBLE) {
            String focusedTag = workspaceLayout.getFocusedWindowTag();
            if (focusedTag == null) {
                if (workspaceLayout.isWindowOpen(LookListFragment.TAG)) {
                    focusedTag = LookListFragment.TAG;
                } else if (workspaceLayout.isWindowOpen(SoundListFragment.TAG)) {
                    focusedTag = SoundListFragment.TAG;
                } else if (workspaceLayout.isWindowOpen(DataListFragment.TAG)) {
                    focusedTag = DataListFragment.TAG;
                } else if (workspaceLayout.isWindowOpen(ScriptFragment.TAG)) {
                    focusedTag = ScriptFragment.TAG;
                }
            }
            if (focusedTag == null || focusedTag.equals(ScriptFragment.TAG)) {
                workspaceLayout.openBrickCategoryWindow();
                return;
            }

            if (DataListFragment.TAG.equals(focusedTag)) {
                handleAddUserDataButton();
            } else if (LookListFragment.TAG.equals(focusedTag)) {
                handleAddLookButton();
            } else if (SoundListFragment.TAG.equals(focusedTag)) {
                handleAddSoundButton();
            } else {
                workspaceLayout.openBrickCategoryWindow();
            }
            return;
        }

		if (getCurrentFragment() instanceof ScriptFragment) {
			((ScriptFragment) getCurrentFragment()).handleAddButton();
			return;
		}
		if (getCurrentFragment() instanceof CatblocksScriptFragment) {
			((CatblocksScriptFragment) getCurrentFragment()).handleAddButton();
			return;
		}
		if (getCurrentFragment() instanceof DataListFragment) {
			handleAddUserDataButton();
			return;
		}
		if (getCurrentFragment() instanceof LookListFragment) {
			handleAddLookButton();
			return;
		}
		if (getCurrentFragment() instanceof SoundListFragment) {
			handleAddSoundButton();
		}
		if (getCurrentFragment() instanceof ListSelectorFragment) {
			handleAddUserListButton();
		}
	}

	public void handleAddSpriteButton() {
		View root = View.inflate(this, R.layout.dialog_new_look, null);

		AlertDialog alertDialog = new AlertDialog.Builder(this)
				.setTitle(R.string.new_sprite_dialog_title)
				.setView(root)
				.create();

		root.findViewById(R.id.dialog_new_look_paintroid).setOnClickListener(view -> {
			new ImportFromPocketPaintLauncher(this)
					.startActivityForResult(SPRITE_POCKET_PAINT);
			alertDialog.dismiss();
		});
		root.findViewById(R.id.dialog_new_look_media_library).setOnClickListener(view -> {
			new ImportFormMediaLibraryLauncher(this, LIBRARY_LOOKS_URL)
					.startActivityForResult(SPRITE_LIBRARY);
			alertDialog.dismiss();
		});
		root.findViewById(R.id.dialog_new_look_gallery).setOnClickListener(view -> {
			new ImportFromFileLauncher(this, "image/*", getString(R.string.select_look_from_gallery))
					.startActivityForResult(SPRITE_FILE);
			alertDialog.dismiss();
		});
		root.findViewById(R.id.dialog_new_look_camera).setOnClickListener(view -> {
			new ImportFromCameraLauncher(this)
					.startActivityForResult(SPRITE_CAMERA);
			alertDialog.dismiss();
		});

		alertDialog.show();
	}

	public void handleAddBackgroundButton() {
		View root = View.inflate(this, R.layout.dialog_new_look, null);

		AlertDialog alertDialog = new AlertDialog.Builder(this)
				.setTitle(R.string.new_look_dialog_title)
				.setView(root)
				.create();

		String mediaLibraryUrl;

		if (projectManager.isCurrentProjectLandscapeMode()) {
			mediaLibraryUrl = LIBRARY_BACKGROUNDS_URL_LANDSCAPE;
		} else {
			mediaLibraryUrl = LIBRARY_BACKGROUNDS_URL_PORTRAIT;
		}

		root.findViewById(R.id.dialog_new_look_paintroid).setOnClickListener(view -> {
			new ImportFromPocketPaintLauncher(this)
					.startActivityForResult(BACKGROUND_POCKET_PAINT);
			alertDialog.dismiss();
		});
		root.findViewById(R.id.dialog_new_look_media_library).setOnClickListener(view -> {
			new ImportFormMediaLibraryLauncher(this, mediaLibraryUrl)
					.startActivityForResult(BACKGROUND_LIBRARY);
			alertDialog.dismiss();
		});
		root.findViewById(R.id.dialog_new_look_gallery).setOnClickListener(view -> {
			new ImportFromFileLauncher(this, "image/*", getString(R.string.select_look_from_gallery))
					.startActivityForResult(BACKGROUND_FILE);
			alertDialog.dismiss();
		});
		root.findViewById(R.id.dialog_new_look_camera).setOnClickListener(view -> {
			new ImportFromCameraLauncher(this)
					.startActivityForResult(BACKGROUND_CAMERA);
			alertDialog.dismiss();
		});

		alertDialog.show();
	}

	public void handleAddLookButton() {
		new CreateLookDialog(
				this,
				() -> {
					new ImportFromPocketPaintLauncher(this)
							.startActivityForResult(LOOK_POCKET_PAINT);
					return kotlin.Unit.INSTANCE;
				},
				() -> {
					new ImportFromFileLauncher(this, "image/*",
							getString(R.string.select_look_from_gallery))
							.startActivityForResult(LOOK_FILE);
					return kotlin.Unit.INSTANCE;
				}).show();
	}

	public void handleAddSoundButton() {
		new CreateSoundDialog(
				this,
				() -> {
					startActivityForResult(new Intent(this, SoundRecorderActivity.class), SOUND_RECORD);
					return kotlin.Unit.INSTANCE;
				},
				() -> {
					new ImportFromFileLauncher(this, "audio/*",
							getString(R.string.sound_select_source))
							.startActivityForResult(SOUND_FILE);
					return kotlin.Unit.INSTANCE;
				}).show();
	}

	public void handleAddUserDataButton() {
		View view = View.inflate(this, R.layout.dialog_new_user_data, null);

		CheckBox makeListCheckBox = view.findViewById(R.id.make_list);
		makeListCheckBox.setVisibility(View.VISIBLE);

		RadioButton multiplayerRadioButton = view.findViewById(R.id.multiplayer);
		if (SettingsFragment.isMultiplayerVariablesPreferenceEnabled(getApplicationContext())) {
			multiplayerRadioButton.setVisibility(View.VISIBLE);
			multiplayerRadioButton.setOnCheckedChangeListener((buttonView, isChecked) -> {
				makeListCheckBox.setEnabled(!isChecked);
			});
		}

		RadioButton addToProjectUserDataRadioButton = view.findViewById(R.id.global);

		List<UserData> variables = new ArrayList<>();

		ProjectManager projectManager = ProjectManager.getInstance();
		currentSprite = projectManager.getCurrentSprite();
		currentProject = projectManager.getCurrentProject();

		variables.addAll(currentProject.getUserVariables());
		variables.addAll(currentProject.getMultiplayerVariables());
		variables.addAll(currentSprite.getUserVariables());

		List<UserData> lists = new ArrayList<>();
		lists.addAll(currentProject.getUserLists());
		lists.addAll(currentSprite.getUserLists());

		DuplicateInputTextWatcher<UserData> textWatcher = new DuplicateInputTextWatcher(variables);
		TextInputDialog.Builder builder = new TextInputDialog.Builder(this);
		UniqueNameProvider uniqueVariableNameProvider = builder.createUniqueNameProvider(R.string.default_variable_name);
		UniqueNameProvider uniqueListNameProvider = builder.createUniqueNameProvider(R.string.default_list_name);
		generatedVariableName = uniqueVariableNameProvider.getUniqueName(getString(R.string.default_variable_name), null);
		builder.setTextWatcher(textWatcher)
				.setText(generatedVariableName)
				.setPositiveButton(getString(R.string.ok), (TextInputDialog.OnClickListener) (dialog, textInput) -> {
					boolean addToProjectUserData = addToProjectUserDataRadioButton.isChecked();
					boolean addToMultiplayerData = multiplayerRadioButton.isChecked();

					PreferenceManager.getDefaultSharedPreferences(this).edit()
							.putBoolean(INDEXING_VARIABLE_PREFERENCE_KEY, false).apply();

					if (makeListCheckBox.isChecked()) {
						UserList userList = new UserList(textInput);
						if (addToProjectUserData) {
							currentProject.addUserList(userList);
						} else {
							currentSprite.addUserList(userList);
						}
					} else {
						UserVariable userVariable = new UserVariable(textInput);
						if (addToMultiplayerData) {
							currentProject.addMultiplayerVariable(userVariable);
						} else if (addToProjectUserData) {
							currentProject.addUserVariable(userVariable);
						} else {
							currentSprite.addUserVariable(userVariable);
						}
					}

					if (getCurrentFragment() instanceof DataListFragment) {
						((DataListFragment) getCurrentFragment()).initializeAdapter();
					}
				});

		final AlertDialog alertDialog = builder.setTitle(R.string.formula_editor_variable_dialog_title)
				.setView(view)
				.setNegativeButton(getString(R.string.cancel), null)
				.create();

		makeListCheckBox.setOnCheckedChangeListener((compoundButton, checked) -> {
			TextInputEditText textInputEditText = alertDialog.findViewById(R.id.input_edit_text);
			String currentName = textInputEditText.getText().toString();
			if (checked) {
				alertDialog.setTitle(getString(R.string.formula_editor_list_dialog_title));
				textWatcher.setOriginalScope(lists);
				if (currentName.equals(generatedVariableName)) {
					generatedVariableName = uniqueListNameProvider.getUniqueName(getString(R.string.default_list_name),
							null);
					textInputEditText.setText(generatedVariableName);
				}
			} else {
				alertDialog.setTitle(getString(R.string.formula_editor_variable_dialog_title));
				textWatcher.setOriginalScope(variables);
				if (currentName.equals(generatedVariableName)) {
					generatedVariableName =
							uniqueVariableNameProvider.getUniqueName(getString(R.string.default_variable_name),
									null);
					textInputEditText.setText(generatedVariableName);
				}
			}
			multiplayerRadioButton.setEnabled(!checked);
		});

		alertDialog.show();
	}

	public void handleAddUserListButton() {
		View view = View.inflate(this, R.layout.dialog_new_user_data, null);
		RadioButton addToProjectUserDataRadioButton = view.findViewById(R.id.global);

		List<UserData> lists = new ArrayList<>();
		lists.addAll(currentProject.getUserLists());
		lists.addAll(currentSprite.getUserLists());

		DuplicateInputTextWatcher<UserData> textWatcher = new DuplicateInputTextWatcher<>(lists);

		TextInputDialog.Builder builder = new TextInputDialog.Builder(this)
				.setTextWatcher(textWatcher)
				.setPositiveButton(getString(R.string.ok), (TextInputDialog.OnClickListener) (dialog, textInput) -> {
					boolean addToProjectUserData = addToProjectUserDataRadioButton.isChecked();

					UserList userList = new UserList(textInput);
					if (addToProjectUserData) {
						currentProject.addUserList(userList);
					} else {
						currentSprite.addUserList(userList);
					}

					if (getCurrentFragment() instanceof ListSelectorFragment) {
						((ListSelectorFragment) getCurrentFragment()).notifyDataSetChanged();
					}
				});

		final AlertDialog alertDialog = builder.setTitle(R.string.formula_editor_list_dialog_title)
				.setView(view)
				.create();

		alertDialog.show();
	}

	public void handlePlayButton(View view) {
		Fragment currentFragment = getCurrentFragment();
		if (currentFragment instanceof ScriptFragment) {
			((ScriptFragment) currentFragment).cancelPendingSearch();
			if (((ScriptFragment) currentFragment).isCurrentlyHighlighted()) {
				((ScriptFragment) currentFragment).cancelHighlighting();
			}
			if (((ScriptFragment) currentFragment).isCurrentlyMoving()) {
				((ScriptFragment) getCurrentFragment()).highlightMovingItem();
				return;
			}
		}

		while (getSupportFragmentManager().getBackStackEntryCount() > 0) {
			getSupportFragmentManager().popBackStack();
		}
		StageActivity.handlePlayButton(projectManager, this);
	}

	@Nullable
	@Override
	public ActionMode startActionMode(ActionMode.Callback callback) {
		Fragment fragment = getCurrentFragment();
		if (isFragmentWithTablayout(fragment)) {
			removeTabLayout(this);
		}
		return super.startActionMode(callback);
	}

	@Override
	public void onActionModeFinished(ActionMode mode) {
		Fragment fragment = getCurrentFragment();
		if (isFragmentWithTablayout(fragment) && (!(fragment instanceof ScriptFragment) || !((ScriptFragment) fragment).isFinderOpen())) {
			addTabLayout(this, getTabPositionInSpriteActivity(fragment));
		}
		super.onActionModeFinished(mode);
	}

	public void setCurrentSprite(Sprite sprite) {
		currentSprite = sprite;
	}

	public void setCurrentSceneAndSprite(Scene scene, Sprite sprite) {
		this.currentScene = scene;
		this.currentSprite = sprite;
	}

	public void removeTabs() {
		removeTabLayout(this);
	}

	public void addTabs() {
		addTabLayout(this, getTabPositionInSpriteActivity(getCurrentFragment()));
	}

	private void reloadProjectFromDisk() {
		final File projectDir = projectManager.getCurrentProject().getDirectory();
		if (projectDir == null) {
			return;
		}

		final String previousSceneName = projectManager.getCurrentlyEditedScene() != null ?
				projectManager.getCurrentlyEditedScene().getName() : null;
		final String previousSpriteName = projectManager.getCurrentSprite() != null ?
				projectManager.getCurrentSprite().getName() : null;

		final ProjectReloadOverlay overlay = ProjectReloadOverlay.show(this);

		new Thread(new Runnable() {
			@Override
			public void run() {
				try {
					projectManager.loadProject(projectDir);

					runOnUiThread(new Runnable() {
						@Override
						public void run() {
							Project project = projectManager.getCurrentProject();
							Scene scene = null;
							if (previousSceneName != null) {
								scene = project.getSceneByName(previousSceneName);
							}
							if (scene == null) {
								scene = project.getDefaultScene();
							}
							projectManager.setCurrentlyEditedScene(scene);

							Sprite sprite = null;
							if (previousSpriteName != null && scene != null) {
								for (Sprite s : scene.getSpriteList()) {
									if (s.getName().equals(previousSpriteName)) {
										sprite = s;
										break;
									}
								}
							}
							if (sprite == null && scene != null) {
								sprite = scene.getBackgroundSprite();
							}
							projectManager.setCurrentSprite(sprite);

							currentProject = project;
							currentScene = scene;
							currentSprite = sprite;

							org.catrobat.catroid.content.RuntimeMutationTracker.INSTANCE.reset();

							refreshUiAfterProjectReload();
						}
					});
				} catch (final Exception e) {
					Log.e(TAG, "Failed to reload project from disk", e);
					runOnUiThread(new Runnable() {
						@Override
						public void run() {
							ToastUtil.showError(SpriteActivity.this, R.string.error_load_project);
						}
					});
				} finally {
					overlay.hide();
				}
			}
		}).start();
	}

	private void refreshUiAfterProjectReload() {
		boolean isFreeWindowModeEnabled = PreferenceManager.getDefaultSharedPreferences(this)
				.getBoolean("pref_free_window_mode", false);

		if (isFreeWindowModeEnabled) {
			java.util.Map<String, kotlin.Pair<String, kotlin.jvm.functions.Function0<Fragment>>> creators = new java.util.HashMap<>();
			creators.put(ScriptFragment.TAG, new kotlin.Pair<>("Скрипты", ScriptFragment::new));
			creators.put(LookListFragment.TAG, new kotlin.Pair<>("Образы", LookListFragment::new));
			creators.put(SoundListFragment.TAG, new kotlin.Pair<>("Звуки", SoundListFragment::new));

			workspaceLayout.restoreLayoutState(creators);
		} else {
			int fragmentPosition = getTabPositionInSpriteActivity(getCurrentFragment());
			if (fragmentPosition == -1) {
				fragmentPosition = FRAGMENT_SCRIPTS;
			}
			loadFragment(this, fragmentPosition);
			addTabLayout(this, fragmentPosition);
		}
		if (getSupportActionBar() != null) {
			getSupportActionBar().setTitle(createActionBarTitle());
		}
	}
}
