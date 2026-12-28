package org.catrobat.catroid.test.robolectric.bricks;

import android.view.View;
import android.os.Looper;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.Spinner;
import android.widget.ListPopupWindow;
import android.widget.ListView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.R;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.bricks.SetVariableBrick;
import org.catrobat.catroid.content.bricks.WhenVariableChangedBrick;
import org.catrobat.catroid.content.bricks.brickspinner.BrickSpinner;
import org.catrobat.catroid.content.bricks.brickspinner.UserVariableBrickTextInputDialogBuilder;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowListPopupWindow;

import java.util.ArrayList;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class NewVariableDialogTest {

	private AppCompatActivity activity;
	private Project project;
	private Sprite sprite;

	@Before
	public void setUp() {
		activity = Robolectric.buildActivity(AppCompatActivity.class).setup().get();
		project = new Project(activity, "variable-dialog-test");
		sprite = new Sprite("sprite");
		project.getDefaultScene().addSprite(sprite);
		ProjectManager.getInstance().setCurrentProject(project);
		ProjectManager.getInstance().setCurrentSprite(sprite);
		ProjectManager.getInstance().setCurrentlyEditedScene(project.getDefaultScene());
	}

	@After
	public void tearDown() {
		ProjectManager.getInstance().resetProjectManager();
	}

	@Test
	public void creationDialogDoesNotExposeVariableLockControls() {
		AlertDialog dialog = openDialog();

		for (String name : new String[] {"protected_var", "password_input", "password_edit_text"}) {
			int id = activity.getResources().getIdentifier(name, "id",
					activity.getResources().getResourcePackageName(R.id.input));
			assertNull(dialog.findViewById(id));
		}
	}

	@Test
	public void emptyListCreatesAnOrdinaryGlobalVariable() {
		AlertDialog dialog = openDialog();
		EditText name = dialog.findViewById(R.id.input_edit_text);
		name.setText("score");

		dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();

		assertEquals(1, project.getUserVariables().size());
		assertEquals("score", project.getUserVariables().get(0).getName());
		assertFalse(project.getUserVariables().get(0).isLocked());
	}

	@Test
	public void sceneScopeCreatesAnOrdinarySceneVariable() {
		AlertDialog dialog = openDialog();
		EditText name = dialog.findViewById(R.id.input_edit_text);
		name.setText("scene score");
		((RadioButton) dialog.findViewById(R.id.scene)).setChecked(true);

		dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();

		assertEquals(1, project.getDefaultScene().getSceneVariables().size());
		assertEquals("scene score", project.getDefaultScene().getSceneVariables().get(0).getName());
		assertFalse(project.getDefaultScene().getSceneVariables().get(0).isLocked());
	}

	private AlertDialog openDialog() {
		SetVariableBrick brick = new SetVariableBrick();
		View parent = brick.getView(activity);
		BrickSpinner<UserVariable> spinner = new BrickSpinner<>(R.id.set_variable_spinner,
				parent, new ArrayList<>());
		return new UserVariableBrickTextInputDialogBuilder(project, sprite, null, activity, spinner).show();
	}

	@Test
	public void variableChangedEventCanCreateItsFirstVariable() {
		WhenVariableChangedBrick brick = new WhenVariableChangedBrick();
		View brickView = brick.getView(activity);
		activity.setContentView(brickView);
		Spinner spinner = brickView.findViewById(R.id.when_var_changed_spinner);
		shadowOf(Looper.getMainLooper()).idle();
		spinner.performClick();
		shadowOf(Looper.getMainLooper()).idle();
		ListPopupWindow popup = ShadowListPopupWindow.getLatestListPopupWindow();
		ListView list = popup != null && popup.isShowing() ? popup.getListView()
				: ((android.app.AlertDialog) ShadowDialog.getLatestDialog()).getListView();
		list.performItemClick(list.getAdapter().getView(0, null, list), 0, list.getItemIdAtPosition(0));
		shadowOf(Looper.getMainLooper()).idle();
		AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
		assertNotNull(dialog);
		((EditText) dialog.findViewById(R.id.input_edit_text)).setText("watched");

		dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();

		assertEquals(1, project.getUserVariables().size());
		assertSame(project.getUserVariables().get(0),
				((org.catrobat.catroid.content.WhenVariableChangedScript) brick.getScript()).getMonitoredVariable());
	}
}
