package org.catrobat.catroid.test.robolectric.formulaeditor;

import android.content.Intent;
import android.os.Parcel;
import android.widget.EditText;
import android.widget.TextView;
import android.view.View;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.R;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.UserDefinedScript;
import org.catrobat.catroid.content.bricks.UserDefinedBrick;
import org.catrobat.catroid.content.bricks.RepeatBrick;
import org.catrobat.catroid.content.bricks.UserDefinedReceiverBrick;
import org.catrobat.catroid.content.bricks.WaitBrick;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.Operators;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.catrobat.catroid.ui.formulaeditor.FormulaEditor2Activity;
import org.catrobat.catroid.ui.formulaeditor.FormulaEditor2Scope;
import org.catrobat.catroid.userbrick.UserDefinedBrickData;
import org.catrobat.catroid.userbrick.UserDefinedBrickInput;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowDialog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.NUMBER;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.OPERATOR;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
public class FormulaEditor2ActivityTest {

	private Scope scope;

	@Before
	public void setUp() {
		Project project = new Project(RuntimeEnvironment.getApplication(), "formula-editor-test");
		Sprite sprite = new Sprite("sprite");
		project.getDefaultScene().addSprite(sprite);
		ProjectManager.getInstance().setCurrentProject(project);
		ProjectManager.getInstance().setCurrentSprite(sprite);
		ProjectManager.getInstance().setCurrentlyEditedScene(project.getDefaultScene());
		scope = new Scope(project, sprite, null);
	}

	@After
	public void tearDown() {
		ProjectManager.getInstance().resetProjectManager();
	}

	@Test
	public void editedAdditionReturnsAstInsteadOfStringLiteral() throws Exception {
		FormulaEditor2Activity activity = open(new Formula(0));
		EditText input = activity.findViewById(R.id.formula_editor_edit_field);

		input.setText("2+3");
		activity.onSupportNavigateUp();

		Formula result = (Formula) Shadows.shadowOf(activity).getResultIntent()
				.getSerializableExtra(FormulaEditor2Activity.EXTRA_RESULT_FORMULA);
		assertEquals(OPERATOR, result.getRoot().getElementType());
		assertEquals(5d, result.interpretDouble(scope), 0d);
	}

	@Test
	public void computeEvaluatesAddition() {
		FormulaEditor2Activity activity = open(new Formula(0));
		EditText input = activity.findViewById(R.id.formula_editor_edit_field);

		input.setText("2+3");
		activity.findViewById(R.id.formula_editor_keyboard_compute).performClick();

		TextView message = ShadowDialog.getLatestDialog().findViewById(android.R.id.message);
		assertEquals("= 5", message.getText().toString());
	}

	@Test
	public void computeUsesLocalizedBooleanResult() {
		FormulaEditor2Activity activity = open(new Formula(0));
		EditText input = activity.findViewById(R.id.formula_editor_edit_field);
		input.setText("2<3");

		activity.findViewById(R.id.formula_editor_keyboard_compute).performClick();

		TextView message = ShadowDialog.getLatestDialog().findViewById(android.R.id.message);
		assertEquals("= " + activity.getString(R.string.formula_editor_true), message.getText().toString());
	}

	@Test
	public void untouchedFormulaKeepsItsTree() throws Exception {
		Formula original = new Formula(new FormulaElement(OPERATOR, Operators.PLUS.name(), null,
				new FormulaElement(NUMBER, "2", null), new FormulaElement(NUMBER, "3", null)));
		FormulaEditor2Activity activity = open(original);

		activity.findViewById(R.id.formula_editor_edit_field).dispatchKeyEvent(
				new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER));

		Formula result = (Formula) Shadows.shadowOf(activity).getResultIntent()
				.getSerializableExtra(FormulaEditor2Activity.EXTRA_RESULT_FORMULA);
		assertEquals(OPERATOR, result.getRoot().getElementType());
		assertEquals(5d, result.interpretDouble(scope), 0d);
		assertNotSame(original.getRoot(), result.getRoot());
	}

	@Test
	public void undoRestoresStateBeforeFirstEdit() {
		FormulaEditor2Activity activity = open(new Formula(2));
		EditText input = activity.findViewById(R.id.formula_editor_edit_field);
		String initial = input.getText().toString();

		input.setText("2+3");
		activity.findViewById(R.id.formula_editor_keyboard_undo).performClick();

		assertEquals(initial, input.getText().toString());
	}

	@Test
	public void invalidExpressionDoesNotCloseEditor() {
		FormulaEditor2Activity activity = open(new Formula(2));
		EditText input = activity.findViewById(R.id.formula_editor_edit_field);

		input.setText("2+");
		activity.onSupportNavigateUp();
		activity.onSupportNavigateUp();

		assertFalse(activity.isFinishing());
	}

	@Test
    public void selectedColorIsReturnedAsStringFormula() throws Exception {
		FormulaEditor2Activity activity = open(new Formula(0));
		((EditText) activity.findViewById(R.id.formula_editor_edit_field)).setText("");
		activity.findViewById(R.id.formula_editor_keyboard_color_picker).performClick();
		android.app.Dialog picker = ShadowDialog.getLatestDialog();
		ArrayList<View> buttons = new ArrayList<>();
		picker.getWindow().getDecorView().findViewsWithText(buttons,
				activity.getString(R.string.neopaint_text_ok), View.FIND_VIEWS_WITH_TEXT);

		buttons.get(0).performClick();
		activity.onSupportNavigateUp();

		Formula result = (Formula) Shadows.shadowOf(activity).getResultIntent()
				.getSerializableExtra(FormulaEditor2Activity.EXTRA_RESULT_FORMULA);
		assertEquals(FormulaElement.ElementType.STRING, result.getRoot().getElementType());
        assertEquals("#FFFFFFFF", result.interpretString(scope));
    }

    @Test
    public void editedUserDefinedInputKeepsItsIdentityAndEditorScope() throws Exception {
        UserDefinedBrickInput input = new UserDefinedBrickInput("speed");
        input.setValue(new Formula(2));
        UserDefinedBrickInput label = new UserDefinedBrickInput("label");
        label.setValue(new Formula("007 путь \\ 'text'"));
        UserDefinedBrick definition = new UserDefinedBrick(Arrays.<UserDefinedBrickData>asList(input, label));
        UserDefinedScript script = (UserDefinedScript) new UserDefinedReceiverBrick(definition).getScript();
        script.setUserDefinedBrickInputs(Collections.<Object>singletonList(new UserVariable("speed", 99d)));
        Formula original = new Formula(new FormulaElement(OPERATOR, Operators.PLUS.name(), null,
                new FormulaElement(FormulaElement.ElementType.USER_DEFINED_BRICK_INPUT, "speed", null),
                new FormulaElement(NUMBER, "1", null)));
        WaitBrick brick = new WaitBrick(original);
        script.addBrick(brick);
        script.setParents();
        Intent intent = new Intent(RuntimeEnvironment.getApplication(), FormulaEditor2Activity.class)
                .putExtra(FormulaEditor2Activity.EXTRA_FORMULA, original)
                .putExtra(FormulaEditor2Scope.EXTRA_INPUTS,
                        FormulaEditor2Scope.captureInputs(RuntimeEnvironment.getApplication(), brick));
        intent = parcelRoundTrip(intent);
        FormulaEditor2Activity activity = Robolectric.buildActivity(FormulaEditor2Activity.class, intent).setup().get();
        EditText text = activity.findViewById(R.id.formula_editor_edit_field);

        text.setText(text.getText().toString().replace("1", "3"));
        activity.onSupportNavigateUp();

        Formula result = (Formula) Shadows.shadowOf(activity).getResultIntent()
                .getSerializableExtra(FormulaEditor2Activity.EXTRA_RESULT_FORMULA);
        assertEquals(FormulaElement.ElementType.USER_DEFINED_BRICK_INPUT, result.getRoot().leftChild.getElementType());
        assertEquals("speed", result.getRoot().leftChild.getInternTokenList().get(0).getTokenStringValue());
        Scope editorScope = FormulaEditor2Scope.fromIntent(intent, scope.getProject(), scope.getSprite());
        assertEquals(5d, result.interpretDouble(editorScope), 0d);
        Formula labelFormula = new Formula(new FormulaElement(
                FormulaElement.ElementType.USER_DEFINED_BRICK_INPUT, "label", null));
        assertEquals("007 путь \\ 'text'", labelFormula.interpretString(editorScope));
        assertEquals(99d, script.getUserDefinedBrickInput("speed").getValue());
    }

    private Intent parcelRoundTrip(Intent intent) {
        Parcel output = Parcel.obtain();
        Parcel input = Parcel.obtain();
        try {
            intent.writeToParcel(output, 0);
            byte[] encoded = output.marshall();
            input.unmarshall(encoded, 0, encoded.length);
            input.setDataPosition(0);
            Intent restored = Intent.CREATOR.createFromParcel(input);
            restored.setExtrasClassLoader(FormulaEditor2Activity.class.getClassLoader());
            return restored;
        } finally {
            output.recycle();
            input.recycle();
        }
    }

    @Test
    public void nestedFormulaInsideFloatingCompositeHasNoCapturedInputs() {
        WaitBrick child = new WaitBrick(2);
        RepeatBrick floating = new RepeatBrick(new Formula(2));
        floating.addBrick(child);
        floating.setParent(null);
        assertSame(floating, child.getParent());

        assertTrue(FormulaEditor2Scope.captureInputs(RuntimeEnvironment.getApplication(), child).isEmpty());

        assertSame(floating, child.getParent());
    }

    @Test
    public void ownBrickInputsAreResolvedFromSpriteBeforeReceiverViewExists() {
        UserDefinedBrick definition = new UserDefinedBrick();
        UserDefinedBrickInput input = new UserDefinedBrickInput("speed");
        input.setValue(new Formula(2));
        definition.getUserDefinedBrickDataList().add(input);
        scope.getSprite().addUserDefinedBrick(definition);
        UserDefinedScript script = new UserDefinedScript(definition.getUserDefinedBrickID());
        WaitBrick brick = new WaitBrick(2);
        script.addBrick(brick);
        script.setParents();

        assertEquals(Collections.singletonMap("speed", "2"),
                FormulaEditor2Scope.captureInputs(RuntimeEnvironment.getApplication(), brick));
    }

	private FormulaEditor2Activity open(Formula formula) {
		Intent intent = new Intent(RuntimeEnvironment.getApplication(), FormulaEditor2Activity.class)
				.putExtra(FormulaEditor2Activity.EXTRA_FORMULA, formula);
		return Robolectric.buildActivity(FormulaEditor2Activity.class, intent).setup().get();
	}
}
