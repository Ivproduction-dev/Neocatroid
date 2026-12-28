package org.catrobat.catroid.test.robolectric.bricks;

import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Spinner;

import org.catrobat.catroid.common.Nameable;
import org.catrobat.catroid.content.bricks.brickspinner.BrickSpinner;
import org.catrobat.catroid.content.bricks.brickspinner.EditOption;
import org.catrobat.catroid.content.bricks.brickspinner.NewOption;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;

import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BrickSpinnerActionTest {

	private FrameLayout parent;
	private Spinner spinner;
	private BrickSpinner.OnItemSelectedListener<UserVariable> listener;

	@Before
	@SuppressWarnings("unchecked")
	public void setUp() {
		parent = new FrameLayout(RuntimeEnvironment.getApplication());
		spinner = new Spinner(parent.getContext());
		spinner.setId(1234);
		parent.addView(spinner);
		listener = mock(BrickSpinner.OnItemSelectedListener.class);
	}

	@Test
	public void newOptionWorksOnRepeatedSelection() {
		BrickSpinner<UserVariable> control = create(new NewOption("new"), new EditOption("edit"));
		View row = spinner.getAdapter().getDropDownView(0, null, parent);

		tap(row);
		tap(row);

		verify(listener, times(2)).onNewOptionSelected(1234);
		control.onItemSelected(spinner, row, 0, 0);
		verify(listener, times(2)).onNewOptionSelected(1234);
	}

	@Test
	public void editOptionWorksOnRepeatedSelection() {
		create(new NewOption("new"), new EditOption("edit"));
		View row = spinner.getAdapter().getDropDownView(1, null, parent);

		tap(row);
		tap(row);

		verify(listener, times(2)).onEditOptionSelected(1234);
	}

	@Test
	public void emptyVariableListCreatesOncePerCompletedTap() {
		create(new NewOption("new"));

		tap(spinner);
		tap(spinner);

		verify(listener, times(2)).onNewOptionSelected(1234);
	}

	@Test
	public void cancelledTouchDoesNotCreateVariable() {
		create(new NewOption("new"));

		dispatch(spinner, MotionEvent.ACTION_DOWN);
		dispatch(spinner, MotionEvent.ACTION_CANCEL);

		verify(listener, never()).onNewOptionSelected(1234);
	}

	@Test
	public void changingVariableOutsideScriptFragmentDoesNotCrash() {
		UserVariable first = new UserVariable("first");
		UserVariable second = new UserVariable("second");
		BrickSpinner<UserVariable> control = create(first, second);
		control.setSelection(first);
		clearInvocations(listener);

		control.onItemSelected(spinner, spinner, 1, 1);

		verify(listener).onItemSelected(1234, second);
	}

	private BrickSpinner<UserVariable> create(Nameable... items) {
		BrickSpinner<UserVariable> control = new BrickSpinner<>(1234, parent,
				new ArrayList<>(Arrays.asList(items)));
		control.setOnItemSelectedListener(listener);
		return control;
	}

	private void tap(View view) {
		dispatch(view, MotionEvent.ACTION_DOWN);
		dispatch(view, MotionEvent.ACTION_UP);
	}

	private void dispatch(View view, int action) {
		MotionEvent event = MotionEvent.obtain(0, 0, action, 0, 0, 0);
		view.dispatchTouchEvent(event);
		event.recycle();
	}
}
