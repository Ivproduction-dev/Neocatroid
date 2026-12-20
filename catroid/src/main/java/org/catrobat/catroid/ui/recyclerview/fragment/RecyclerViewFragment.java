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

package org.catrobat.catroid.ui.recyclerview.fragment;

import android.content.Context;
import android.graphics.PointF;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.Log;
import android.view.ActionMode;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.catrobat.catroid.R;
import org.catrobat.catroid.common.Nameable;
import org.catrobat.catroid.merge.NewProjectNameTextWatcher;
import org.catrobat.catroid.ui.BottomBar;
import org.catrobat.catroid.ui.animation.DeckShuffleAnimator;
import org.catrobat.catroid.ui.dialogs.RenameDialog;
import org.catrobat.catroid.ui.controller.BackpackListManager;
import org.catrobat.catroid.ui.recyclerview.adapter.ExtendedRVAdapter;
import org.catrobat.catroid.ui.recyclerview.adapter.MultiViewSpriteAdapter;
import org.catrobat.catroid.ui.recyclerview.adapter.RVAdapter;
import org.catrobat.catroid.ui.recyclerview.adapter.draganddrop.TouchHelperCallback;
import org.catrobat.catroid.ui.recyclerview.adapter.multiselection.MultiSelectionManager;
import org.catrobat.catroid.ui.recyclerview.dialog.TextInputDialog;
import org.catrobat.catroid.ui.recyclerview.dialog.textwatcher.DuplicateInputTextWatcher;
import org.catrobat.catroid.ui.recyclerview.util.UniqueNameProvider;
import org.catrobat.catroid.ui.recyclerview.viewholder.CheckableViewHolder;
import org.catrobat.catroid.utils.ToastUtil;
import org.jetbrains.annotations.NotNull;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.List;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.PluralsRes;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import static org.catrobat.catroid.common.SharedPreferenceKeys.SORT_PROJECTS_PREFERENCE_KEY;

public abstract class RecyclerViewFragment<T extends Nameable> extends Fragment implements
		ActionMode.Callback,
		RVAdapter.SelectionListener,
		RVAdapter.OnItemClickListener<T> {

	@Retention(RetentionPolicy.SOURCE)
	@IntDef({NONE, BACKPACK, COPY, DELETE, RENAME, MERGE, IMPORT_LOCAL})
	@interface ActionModeType {}

	protected static final int NONE = 0;
	protected static final int BACKPACK = 1;
	protected static final int COPY = 2;
	protected static final int DELETE = 3;
	protected static final int RENAME = 4;
	protected static final int MERGE = 5;
	protected static final int IMPORT_LOCAL = 6;

	private static final String TAG = RecyclerViewFragment.class.getSimpleName();

	protected View parentView;
	protected RecyclerView recyclerView;
	private DeckShuffleAnimator deckShuffleAnimator;
	public static final int DECK_SHUFFLE_TARGET_NONE = 0;
	public static final int DECK_SHUFFLE_TARGET_SCENE = 1;
	public static final int DECK_SHUFFLE_TARGET_SPRITE = 2;
	public static final int DECK_SHUFFLE_TARGET_SCRIPT = 3;
	private static int pendingDeckShuffleInTarget = DECK_SHUFFLE_TARGET_NONE;
	private static int pendingDeckShuffleInPosition = -1;
	private static PointF deckShuffleReturnAnchor;
	protected TextView emptyView;

	protected ExtendedRVAdapter<T> adapter;
	protected ActionMode actionMode;

	protected String sharedPreferenceDetailsKey = "";

	protected UniqueNameProvider uniqueNameProvider = new UniqueNameProvider();
	protected ItemTouchHelper touchHelper;
	protected int itemCountThreshold = 1;

	protected RecyclerView.AdapterDataObserver observer = new RecyclerView.AdapterDataObserver() {

		@Override
		public void onChanged() {
			super.onChanged();
			setShowEmptyView(shouldShowEmptyView());
		}

		@Override
		public void onItemRangeInserted(int positionStart, int itemCount) {
			super.onItemRangeInserted(positionStart, itemCount);
			setShowEmptyView(shouldShowEmptyView());
		}

		@Override
		public void onItemRangeRemoved(int positionStart, int itemCount) {
			super.onItemRangeRemoved(positionStart, itemCount);
			setShowEmptyView(shouldShowEmptyView());
		}
	};

	boolean shouldShowEmptyView() {
		return adapter.getItemCount() == 0;
	}

	@ActionModeType
	protected int actionModeType = NONE;

	@Override
	public boolean onCreateActionMode(ActionMode mode, Menu menu) {
		mode.getMenuInflater().inflate(R.menu.context_menu, menu);

		switch (actionModeType) {
			case BACKPACK:
				mode.setTitle(getString(R.string.am_backpack));
				break;
			case COPY:
				mode.setTitle(getString(R.string.am_copy));
				break;
			case DELETE:
				mode.setTitle(getString(R.string.am_delete));
				break;
			case RENAME:
				mode.setTitle(getString(R.string.am_rename));
				onRename(menu);
				return true;
			case MERGE:
				adapter.selectionMode = RVAdapter.PAIRS;
				mode.setTitle(R.string.am_merge);
				break;
			case IMPORT_LOCAL:
			case NONE:
				return false;
		}
		adapter.showSettings = false;
		adapter.showRipples = false;
		adapter.showCheckBoxes = true;
		adapter.notifyDataSetChanged();
		return true;
	}

	private void onRename(Menu menu) {
		adapter.selectionMode = RVAdapter.SINGLE;
		adapter.showSettings = false;
		adapter.showRipples = false;
		menu.findItem(R.id.confirm).setVisible(false);
		menu.findItem(R.id.overflow).setVisible(false);
		menu.findItem(R.id.toggle_selection).setVisible(false);

		if (this instanceof SpriteListFragment) {
			((MultiViewSpriteAdapter) adapter).setBackgroundVisible(View.GONE);
			if (((SpriteListFragment) this).isSingleVisibleSprite()) {
				showRenameDialog(adapter.getItems().get(1));
			}
		} else if (adapter.getItemCount() == 1) {
			showRenameDialog(adapter.getItems().get(0));
		}

		adapter.notifyDataSetChanged();
	}

	@Override
	public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
		updateSelectionToggle(menu);
		return true;
	}

	@Override
	public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
		switch (item.getItemId()) {
			case R.id.confirm:
				handleContextualAction();
				break;
			case R.id.toggle_selection:
				adapter.toggleSelection();
				updateSelectionToggle(actionMode.getMenu());
				break;
			default:
				return false;
		}
		return true;
	}

	@Override
	public void onDestroyActionMode(ActionMode mode) {
		resetActionModeParameters();
		adapter.clearSelection();
		BottomBar.showBottomBar(getActivity());
		if (this instanceof SpriteListFragment) {
			((MultiViewSpriteAdapter) adapter).setBackgroundVisible(View.VISIBLE);
		}
	}

	private void handleContextualAction() {
		if (adapter.getSelectedItems().isEmpty()) {
			actionMode.finish();
			return;
		}

		switch (actionModeType) {
			case BACKPACK:
				packItems(adapter.getSelectedItems());
				break;
			case COPY:
				copyItems(adapter.getSelectedItems());
				break;
			case DELETE:
				showDeleteAlert(adapter.getSelectedItems());
				break;
			case RENAME:
				break;
			case MERGE:
				showMergeDialog(adapter.getSelectedItems());
				break;
			case IMPORT_LOCAL:
			case NONE:
				throw new IllegalStateException("ActionModeType not set correctly");
		}
	}

	protected void resetActionModeParameters() {
		actionModeType = NONE;
		actionMode = null;
		adapter.showCheckBoxes = false;
		adapter.showSettings = true;
		adapter.showRipples = true;
		adapter.selectionMode = RVAdapter.MULTIPLE;
	}

	@Override
	public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
		parentView = inflater.inflate(R.layout.fragment_list_view, container, false);
		recyclerView = parentView.findViewById(R.id.recycler_view);
		emptyView = parentView.findViewById(R.id.empty_view);
		setShowProgressBar(true);
		setHasOptionsMenu(true);
		return parentView;
	}

	@Override
	public void onActivityCreated(Bundle savedInstance) {
		super.onActivityCreated(savedInstance);
		if (getActivity().isFinishing()) {
			return;
		}
		initializeAdapter();
	}

	public void onAdapterReady() {
		adapter.showDetails = PreferenceManager.getDefaultSharedPreferences(getActivity())
				.getBoolean(sharedPreferenceDetailsKey, false);
		recyclerView.setAdapter(adapter);

		adapter.projectsSorted = PreferenceManager.getDefaultSharedPreferences(getActivity())
				.getBoolean(SORT_PROJECTS_PREFERENCE_KEY, false);

		adapter.setSelectionListener(this);
		adapter.setOnItemClickListener(this);

		ItemTouchHelper.Callback callback = new TouchHelperCallback(adapter);
		touchHelper = new ItemTouchHelper(callback);
		touchHelper.attachToRecyclerView(recyclerView);

		setShowProgressBar(false);
	}

	@Override
	public void onResume() {
		super.onResume();

		BackpackListManager.getInstance().loadBackpack();
		int ownTarget = DECK_SHUFFLE_TARGET_NONE;
		if (this instanceof SceneListFragment) {
			ownTarget = DECK_SHUFFLE_TARGET_SCENE;
		} else if (this instanceof SpriteListFragment) {
			ownTarget = DECK_SHUFFLE_TARGET_SPRITE;
		}
		if (ownTarget != DECK_SHUFFLE_TARGET_NONE
				&& pendingDeckShuffleInTarget == ownTarget) {
			pendingDeckShuffleInTarget = DECK_SHUFFLE_TARGET_NONE;
			int position = pendingDeckShuffleInPosition;
			pendingDeckShuffleInPosition = -1;
			if (recyclerView != null) {
				recyclerView.setVisibility(View.INVISIBLE);
			}
			animateDeckShuffleIn(position);
		} else if (recyclerView != null
				&& recyclerView.getVisibility() == View.INVISIBLE) {
			recyclerView.setVisibility(View.VISIBLE);
		}

		adapter.notifyDataSetChanged();
		adapter.registerAdapterDataObserver(observer);
		setShowEmptyView(shouldShowEmptyView());
	}

	@Override
	public void onPause() {
		super.onPause();
		try {
			adapter.unregisterAdapterDataObserver(observer);
		} catch (IllegalStateException exception) {
			Log.d(TAG, "Observer was not registered");
		}
	}

	@Override
	public void onStop() {
		super.onStop();
		finishActionMode();
	}

	@Override
	public void onDestroyView() {
		if (deckShuffleAnimator != null) {
			deckShuffleAnimator.cancel();
			deckShuffleAnimator = null;
		}
		super.onDestroyView();
	}

	@Override
	public void onPrepareOptionsMenu(@NotNull Menu menu) {
		super.onPrepareOptionsMenu(menu);
		Context context = getActivity();
		if (context != null && adapter != null) {
			adapter.showDetails = PreferenceManager.getDefaultSharedPreferences(
					context).getBoolean(sharedPreferenceDetailsKey, false);

			if (menu.findItem(R.id.show_details) != null) {
				menu.findItem(R.id.show_details).setTitle(adapter.showDetails
						? R.string.hide_details
						: R.string.show_details);
			}
		}
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		switch (item.getItemId()) {
			case R.id.backpack:
				prepareBackpackActionMode();
				break;
			case R.id.copy:
				prepareActionMode(COPY);
				break;
			case R.id.delete:
				prepareActionMode(DELETE);
				break;
			case R.id.rename:
				startActionMode(RENAME);
				break;
			case R.id.merge:
				startActionMode(MERGE);
				break;
			case R.id.show_details:
				adapter.showDetails = !adapter.showDetails;
				PreferenceManager.getDefaultSharedPreferences(getActivity())
						.edit()
						.putBoolean(sharedPreferenceDetailsKey, adapter.showDetails)
						.apply();
				adapter.notifyDataSetChanged();
				break;
			default:
				return super.onOptionsItemSelected(item);
		}
		return true;
	}

	protected void prepareActionMode(int type) {
		if (adapter.getItemCount() == itemCountThreshold) {
			switch (type) {
				case COPY:
					copyItems(adapter.getItems()
							.subList(itemCountThreshold - 1, adapter.getItemCount()));
					break;
				case DELETE:
					deleteItems(adapter.getItems()
							.subList(itemCountThreshold - 1, adapter.getItemCount()));
					break;
				default:
					break;
			}
		} else {
			startActionMode(type);
		}
	}

	private void prepareBackpackActionMode() {
		if (adapter.getItemCount() == itemCountThreshold) {
		}

		if (isBackpackEmpty()) {
			startActionMode(BACKPACK);
		} else if (adapter.getItems().isEmpty()) {
			switchToBackpack();
		} else {
			showBackpackModeChooser();
		}
	}

	private void startActionMode(@ActionModeType int type) {
		if (adapter.getItems().isEmpty()) {
			ToastUtil.showError(getActivity(), R.string.am_empty_list);
			resetActionModeParameters();
		} else {
			actionModeType = type;
			actionMode = getActivity().startActionMode(this);
			BottomBar.hideBottomBar(getActivity());
		}
	}

	@Override
	public void onSelectionChanged(int selectedItemCnt) {
		updateSelectionToggle(actionMode.getMenu());
		switch (actionModeType) {
			case BACKPACK:
				actionMode.setTitle(getString(R.string.am_backpack) + " " + selectedItemCnt);
				break;
			case COPY:
				actionMode.setTitle(getString(R.string.am_copy) + " " + selectedItemCnt);
				break;
			case DELETE:
				actionMode.setTitle(getString(R.string.am_delete) + " " + selectedItemCnt);
				break;
			case MERGE:
				actionMode.setTitle(getString(R.string.am_merge) + " " + selectedItemCnt);
				break;
			case RENAME:
			case IMPORT_LOCAL:
				return;
			case NONE:
				throw new IllegalStateException("ActionModeType not set Correctly");
		}
	}

	protected void updateSelectionToggle(Menu menu) {
		if (adapter.selectionMode == RVAdapter.MULTIPLE) {
			MenuItem selectionToggle = menu.findItem(R.id.toggle_selection);
			selectionToggle.setVisible(true);
			menu.findItem(R.id.overflow).setVisible(true);

			if (adapter.getSelectedItems().size() == adapter.getSelectableItemCount()) {
				selectionToggle.setTitle(R.string.deselect_all);
			} else {
				selectionToggle.setTitle(R.string.select_all);
			}
		}
	}

	protected void finishActionMode() {
		adapter.clearSelection();
		setShowProgressBar(false);
		if (actionModeType != NONE && actionModeType != IMPORT_LOCAL) {
			actionMode.finish();
		}
	}

	public void setShowProgressBar(boolean show) {
		parentView.findViewById(R.id.progress_bar).setVisibility(show ? View.VISIBLE : View.GONE);
		recyclerView.setVisibility(show ? View.GONE : View.VISIBLE);
	}

	void setShowEmptyView(boolean visible) {
		emptyView.setVisibility(visible ? View.VISIBLE : View.GONE);
	}

	@Override
	public void onItemClick(T item, MultiSelectionManager selectionManager) {
		if (actionModeType == RENAME) {
			showRenameDialog(item);
		} else {
			if (selectionManager == null) {
				return;
			}
			List<T> items = adapter.getItems();
			selectionManager.toggleSelection(items.indexOf(item));
			onSelectionChanged(selectionManager.getSelectedPositions().size());
			notifyDataSetChanged();
		}
	}

	@Override
	public void onItemLongClick(T item, CheckableViewHolder holder) {
		touchHelper.startDrag(holder);
	}

	public abstract void initializeAdapter();

	public void notifyDataSetChanged() {
		adapter.notifyDataSetChanged();
	}

	protected void showBackpackModeChooser() {
		CharSequence[] items = new CharSequence[] {getString(R.string.pack), getString(R.string.unpack)};
		new AlertDialog.Builder(requireContext())
				.setTitle(R.string.backpack_title)
				.setItems(items, (dialog, which) -> {
					switch (which) {
						case 0:
							startActionMode(BACKPACK);
							break;
						case 1:
							switchToBackpack();
					}
				})
				.show();
	}

	protected abstract void packItems(List<T> selectedItems);
	protected abstract boolean isBackpackEmpty();
	protected abstract void switchToBackpack();

	protected abstract void copyItems(List<T> selectedItems);

	@PluralsRes
	protected abstract int getDeleteAlertTitleId();

	protected void showDeleteAlert(final List<T> selectedItems) {
		new AlertDialog.Builder(requireContext())
				.setTitle(getResources().getQuantityString(getDeleteAlertTitleId(), selectedItems.size()))
				.setMessage(R.string.dialog_confirm_delete)
				.setPositiveButton(R.string.delete, (dialog, id) -> deleteItems(selectedItems))
				.setNegativeButton(R.string.cancel, null)
				.setCancelable(false)
				.show();
	}

	protected abstract void deleteItems(List<T> selectedItems);

	protected void showRenameDialog(T selectedItem) {
		java.util.List<String> existingNames = new java.util.ArrayList<>();
		for (T item : adapter.getItems()) {
			if (item != selectedItem && item != null) {
				existingNames.add(item.getName());
			}
		}
		RenameDialog dialog = new RenameDialog(
				requireContext(),
				getRenameDialogTitle(),
				getRenameDialogHint(),
				selectedItem.getName(),
				existingNames,
				name -> renameItem(selectedItem, name));
		dialog.setOnDismissListener(dialogInterface -> {
			if (this instanceof SpriteListFragment) {
				((MultiViewSpriteAdapter) adapter).setBackgroundVisible(View.VISIBLE);
			}
			if (actionMode != null) {
				finishActionMode();
			}
		});
		dialog.show();
	}

	public static void markPendingDeckShuffleIn(int target, int position) {
		pendingDeckShuffleInTarget = target;
		pendingDeckShuffleInPosition = position;
	}

	public static boolean consumePendingDeckShuffleIn() {
		boolean pending = pendingDeckShuffleInTarget == DECK_SHUFFLE_TARGET_SCRIPT;
		if (pending) {
			pendingDeckShuffleInTarget = DECK_SHUFFLE_TARGET_NONE;
			pendingDeckShuffleInPosition = -1;
		}
		return pending;
	}

	public static void rememberDeckShuffleReturnAnchor(View anchorView, RecyclerView recyclerView) {
		deckShuffleReturnAnchor = null;
		if (anchorView == null || recyclerView == null || !anchorView.isAttachedToWindow()) {
			return;
		}
		int[] recyclerLocation = new int[2];
		int[] viewLocation = new int[2];
		recyclerView.getLocationInWindow(recyclerLocation);
		anchorView.getLocationInWindow(viewLocation);
		deckShuffleReturnAnchor = new PointF(
				viewLocation[0] - recyclerLocation[0] + anchorView.getWidth() / 2f,
				viewLocation[1] - recyclerLocation[1] + anchorView.getHeight() / 2f);
	}

	public static PointF consumeDeckShuffleReturnAnchor() {
		PointF anchor = deckShuffleReturnAnchor;
		deckShuffleReturnAnchor = null;
		return anchor;
	}

	public static void clearDeckShuffleReturnAnchor() {
		deckShuffleReturnAnchor = null;
	}

	public void animateDeckShuffleOut(Runnable then) {
		animateDeckShuffleOut((View) null, then);
	}

	public void animateDeckShuffleOut(View anchorView, Runnable then) {
		if (recyclerView == null || recyclerView.getWidth() == 0) {
			then.run();
			return;
		}
		if (deckShuffleAnimator == null) {
			deckShuffleAnimator = new DeckShuffleAnimator(recyclerView);
		}
		PointF anchor = new PointF(recyclerView.getWidth() / 2f, recyclerView.getHeight() / 2f);
		if (anchorView != null && anchorView.isAttachedToWindow()) {
			int[] recyclerLocation = new int[2];
			int[] viewLocation = new int[2];
			recyclerView.getLocationInWindow(recyclerLocation);
			anchorView.getLocationInWindow(viewLocation);
			anchor = new PointF(
					viewLocation[0] - recyclerLocation[0] + anchorView.getWidth() / 2f,
					viewLocation[1] - recyclerLocation[1] + anchorView.getHeight() / 2f);
		}
		if (recyclerView.getItemAnimator() != null) {
			recyclerView.getItemAnimator().endAnimations();
		}
		deckShuffleAnimator.animateOut(anchor, () -> {
			then.run();
			return kotlin.Unit.INSTANCE;
		});
	}

	public void animateDeckShuffleOut(PointF anchorPoint, Runnable then) {
		if (recyclerView == null || recyclerView.getWidth() == 0 || anchorPoint == null) {
			then.run();
			return;
		}
		if (deckShuffleAnimator == null) {
			deckShuffleAnimator = new DeckShuffleAnimator(recyclerView);
		}
		if (recyclerView.getItemAnimator() != null) {
			recyclerView.getItemAnimator().endAnimations();
		}
		deckShuffleAnimator.animateOut(anchorPoint, () -> {
			then.run();
			return kotlin.Unit.INSTANCE;
		});
	}

	public void animateDeckShuffleIn() {
		animateDeckShuffleIn(-1);
	}

	public void animateDeckShuffleIn(int position) {
		animateDeckShuffleIn(position, 20);
	}

	private void animateDeckShuffleIn(int position, int retriesLeft) {
		if (recyclerView == null) {
			return;
		}
		recyclerView.setVisibility(View.INVISIBLE);
		recyclerView.post(() -> {
			if (recyclerView == null) {
				return;
			}
			if (position >= 0
					&& recyclerView.findViewHolderForAdapterPosition(position) == null) {
				recyclerView.scrollToPosition(position);
			}
			if (recyclerView.getWidth() == 0 || recyclerView.getChildCount() == 0) {
				if (retriesLeft > 0) {
					recyclerView.postDelayed(
							() -> animateDeckShuffleIn(position, retriesLeft - 1), 50);
				} else {
					recyclerView.setVisibility(View.VISIBLE);
				}
				return;
			}
			if (deckShuffleAnimator == null) {
				deckShuffleAnimator = new DeckShuffleAnimator(recyclerView);
			}
			PointF anchor = new PointF(recyclerView.getWidth() / 2f, recyclerView.getHeight() / 2f);
			if (position >= 0) {
				RecyclerView.ViewHolder holder =
						recyclerView.findViewHolderForAdapterPosition(position);
				if (holder != null) {
					View itemView = holder.itemView;
					anchor = new PointF(itemView.getLeft() + itemView.getWidth() / 2f,
							itemView.getTop() + itemView.getHeight() / 2f);
				}
			}
			deckShuffleAnimator.animateIn(anchor, () -> kotlin.Unit.INSTANCE);
		});
	}

	protected void showMergeDialog(List<T> selectedItems) {
		if (adapter.getSelectedItems().size() <= 1) {
			ToastUtil.showError(getContext(), R.string.am_merge_error);
		} else {
			TextInputDialog.Builder builder = new TextInputDialog.Builder(requireContext());

			builder.setHint(getString(R.string.project_name_label))
					.setTextWatcher(new NewProjectNameTextWatcher<>())
					.setPositiveButton(getString(R.string.ok), (TextInputDialog.OnClickListener) (dialog, textInput)
							-> mergeProjects(selectedItems, textInput));

			builder.setTitle(R.string.new_merge_project_dialog_title)
					.setNegativeButton(R.string.cancel, null)
					.show();
		}

		setShowProgressBar(true);
		finishActionMode();
	}

	@StringRes
	protected abstract int getRenameDialogTitle();
	@StringRes
	protected abstract int getRenameDialogHint();

	protected void renameItem(T item, String newName) {
		item.setName(newName);
		finishActionMode();
	}

	protected void mergeProjects(List<T> selectedProjects, String mergeProjectName) {
		ToastUtil.showSuccess(getContext(), R.string.merging_project_text);
		finishActionMode();
	}
}
