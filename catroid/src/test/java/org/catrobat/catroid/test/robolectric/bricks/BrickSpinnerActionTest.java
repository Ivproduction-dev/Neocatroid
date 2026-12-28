package org.catrobat.catroid.test.robolectric.bricks;

import android.app.Activity;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ListPopupWindow;
import android.widget.ListView;
import android.widget.Spinner;

import org.catrobat.catroid.common.Nameable;
import org.catrobat.catroid.content.bricks.brickspinner.BrickSpinner;
import org.catrobat.catroid.content.bricks.brickspinner.EditOption;
import org.catrobat.catroid.content.bricks.brickspinner.NewOption;
import org.catrobat.catroid.content.bricks.brickspinner.StringOption;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowListPopupWindow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@LooperMode(LooperMode.Mode.PAUSED)
public class BrickSpinnerActionTest {

	private ActivityController<Activity> activityController;
	private FrameLayout parent;
	private Spinner spinner;
	private BrickSpinner.OnItemSelectedListener<UserVariable> listener;
	private String previousSpinnerSelectionProperty;

	@Before
	@SuppressWarnings("unchecked")
	public void setUp() {
		previousSpinnerSelectionProperty = System.getProperty("robolectric.useRealSpinnerSelection");
		System.setProperty("robolectric.useRealSpinnerSelection", "true");
		activityController = Robolectric.buildActivity(Activity.class).setup();
		parent = new FrameLayout(activityController.get());
		spinner = new Spinner(parent.getContext(), Spinner.MODE_DROPDOWN);
		spinner.setId(1234);
		parent.addView(spinner, new FrameLayout.LayoutParams(240, 100));
		activityController.get().setContentView(parent);
		listener = mock(BrickSpinner.OnItemSelectedListener.class);
	}

	@After
	public void tearDown() {
		try {
			activityController.pause().stop().destroy();
		} finally {
			if (previousSpinnerSelectionProperty == null) {
				System.clearProperty("robolectric.useRealSpinnerSelection");
			} else {
				System.setProperty("robolectric.useRealSpinnerSelection", previousSpinnerSelectionProperty);
			}
		}
	}

	@Test
	public void newOptionWorksOnRepeatedSelection() {
		create(new NewOption("new"), new EditOption("edit"));

		clickItem(0);
		clickItem(0);

		verify(listener, times(2)).onNewOptionSelected(1234);
		verifyNoMoreInteractions(listener);
	}

	@Test
	public void editOptionWorksOnRepeatedSelection() {
		create(new NewOption("new"), new EditOption("edit"));

		clickItem(1);
		clickItem(1);

		verify(listener, times(2)).onEditOptionSelected(1234);
		verifyNoMoreInteractions(listener);
	}

	@Test
	public void keyboardConfirmationActivatesEachActionOnce() {
		create(new NewOption("new"), new EditOption("edit"));

		for (int position = 0; position < 2; position++) {
			ListPopupWindow dropdown = openDropdown();
			ListView list = dropdown.getListView();
			list.requestFocusFromTouch();
			list.setSelection(position);
			idle();
			list.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
			verifyNoMoreInteractions(listener);

			list.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
			idle();

			assertFalse(dropdown.isShowing());
			if (position == 0) {
				verify(listener).onNewOptionSelected(1234);
			} else {
				verify(listener).onEditOptionSelected(1234);
			}
			verifyNoMoreInteractions(listener);
			clearInvocations(listener);
		}
	}

	@Test
	public void singleNewOptionWorksRepeatedlyThroughAccessibility() {
		create(new NewOption("new"));

		for (int attempt = 0; attempt < 2; attempt++) {
			assertTrue(spinner.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null));
			idle();
			ListPopupWindow dropdown = ShadowListPopupWindow.getLatestListPopupWindow();
			assertNotNull(dropdown);
			assertTrue(dropdown.isShowing());
			View row = rowAt(dropdown.getListView(), 0);

			assertTrue(row.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null));
			idle();

			assertFalse(dropdown.isShowing());
		}

		verify(listener, times(2)).onNewOptionSelected(1234);
		verifyNoMoreInteractions(listener);
	}

	@Test
	public void initialSelectionAndProgrammaticRebindDoNotActivateActions() {
		NewOption newOption = new NewOption("new");
		EditOption editOption = new EditOption("edit");
		BrickSpinner<UserVariable> control = create(newOption, editOption);

		control.setSelection(1);
		idle();
		control.setSelection("new");
		idle();
		control.setSelection("edit");
		idle();
		control = create(newOption);
		control.setSelection((UserVariable) null);
		idle();
		openDropdown();

		verify(listener, never()).onNewOptionSelected(1234);
		verify(listener, never()).onEditOptionSelected(1234);
	}

	@Test
	public void completedDropdownTapActivatesActionOnce() {
		create(new NewOption("new"));
		ListPopupWindow dropdown = openDropdown();
		ListView list = dropdown.getListView();
		View row = rowAt(list, 0);
		float x = row.getLeft() + row.getWidth() / 2f;
		float y = row.getTop() + row.getHeight() / 2f;

		dispatch(list, MotionEvent.ACTION_DOWN, x, y);
		verifyNoMoreInteractions(listener);
		dispatch(list, MotionEvent.ACTION_UP, x, y);
		shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS);

		assertFalse(dropdown.isShowing());
		verify(listener).onNewOptionSelected(1234);
		verifyNoMoreInteractions(listener);
	}

	@Test
	public void cancelledDropdownTouchDoesNotActivateAction() {
		create(new NewOption("new"), new EditOption("edit"));
		ListView list = openDropdown().getListView();
		View row = rowAt(list, 0);

		dispatch(list, MotionEvent.ACTION_DOWN, row.getLeft() + 1, row.getTop() + 1);
		dispatch(list, MotionEvent.ACTION_CANCEL, row.getLeft() + 1, row.getTop() + 1);
		idle();

		verifyNoMoreInteractions(listener);
	}

	@Test
	public void scrollingFromActionRowDoesNotActivateAction() {
		create(new NewOption("new"), new EditOption("edit"));
		ListView list = openDropdown().getListView();
		View row = rowAt(list, 1);
		int touchSlop = ViewConfiguration.get(list.getContext()).getScaledTouchSlop();
		float x = row.getLeft() + row.getWidth() / 2f;
		float y = row.getTop() + row.getHeight() / 2f;

		dispatch(list, MotionEvent.ACTION_DOWN, x, y);
		dispatch(list, MotionEvent.ACTION_MOVE, x, -touchSlop - list.getHeight());
		dispatch(list, MotionEvent.ACTION_UP, x, -touchSlop - list.getHeight());
		idle();

		verifyNoMoreInteractions(listener);
	}

	@Test
	public void normalSelectionAfterActionIsDispatchedOnceOutsideScriptFragment() {
		UserVariable first = new UserVariable("first");
		UserVariable second = new UserVariable("second");
		BrickSpinner<UserVariable> control = create(new NewOption("new"), first, second);
		control.setSelection(first);
		idle();
		clickItem(0);
		clearInvocations(listener);

		clickItem(2);

		verify(listener).onItemSelected(1234, second);
		verifyNoMoreInteractions(listener);
		assertSame(second, control.getSelection());
	}

	@Test
	public void stringSelectionStillUsesStringCallback() {
		create(new StringOption("first"), new StringOption("second"));
		clearInvocations(listener);

		clickItem(1);

		verify(listener).onStringOptionSelected(1234, "second");
		verifyNoMoreInteractions(listener);
	}

	@Test
	@SuppressWarnings("unchecked")
	public void rebindingOpenDropdownReplacesActionListenerWithoutDuplicatingDispatch() {
		create(new NewOption("new"), new EditOption("edit"));
		ListPopupWindow dropdown = openDropdown();
		BrickSpinner<UserVariable> rebound = create(new NewOption("new"), new EditOption("edit"));
		BrickSpinner.OnItemSelectedListener<UserVariable> reboundListener =
				mock(BrickSpinner.OnItemSelectedListener.class);
		rebound.setOnItemSelectedListener(reboundListener);

		ListView list = dropdown.getListView();
		assertTrue(list.performItemClick(rowAt(list, 1), 1, list.getItemIdAtPosition(1)));
		idle();

		assertFalse(dropdown.isShowing());
		verify(reboundListener).onEditOptionSelected(1234);
		verifyNoMoreInteractions(reboundListener, listener);
	}

	private BrickSpinner<UserVariable> create(Nameable... items) {
		BrickSpinner<UserVariable> control = new BrickSpinner<>(1234, parent,
				new ArrayList<>(Arrays.asList(items)));
		control.setOnItemSelectedListener(listener);
		idle();
		return control;
	}

	private ListPopupWindow openDropdown() {
		assertTrue(spinner.performClick());
		idle();
		ListPopupWindow dropdown = ShadowListPopupWindow.getLatestListPopupWindow();
		assertNotNull(dropdown);
		assertTrue(dropdown.isShowing());
		assertNotNull(dropdown.getListView());
		return dropdown;
	}

	private void clickItem(int position) {
		ListPopupWindow dropdown = openDropdown();
		ListView list = dropdown.getListView();
		assertTrue(list.performItemClick(rowAt(list, position), position, list.getItemIdAtPosition(position)));
		idle();
		assertFalse(dropdown.isShowing());
	}

	private View rowAt(ListView list, int position) {
		View row = list.getChildAt(position - list.getFirstVisiblePosition());
		assertNotNull(row);
		assertSame(list, row.getParent());
		return row;
	}

	private void idle() {
		shadowOf(Looper.getMainLooper()).idle();
	}

	private void dispatch(View view, int action, float x, float y) {
		MotionEvent event = MotionEvent.obtain(0, 0, action, x, y, 0);
		view.dispatchTouchEvent(event);
		event.recycle();
	}
}
