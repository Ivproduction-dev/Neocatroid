package org.catrobat.catroid.test.robolectric.bricks;

import android.app.Activity;
import android.content.Intent;
import android.view.ViewGroup;
import android.widget.EditText;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.R;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.StartScript;
import org.catrobat.catroid.content.bricks.Brick;
import org.catrobat.catroid.content.bricks.FormulaBrick;
import org.catrobat.catroid.content.bricks.SetXBrick;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.io.XstreamSerializer;
import org.catrobat.catroid.ui.formulaeditor.FormulaEditor2Activity;
import org.catrobat.catroid.ui.sceneeditor.ScriptCanvasActivity;
import org.catrobat.catroid.ui.sceneeditor.ScriptCanvasView;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import static org.catrobat.catroid.content.bricks.Brick.BrickField.X_POSITION;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.OPERATOR;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ScriptCanvasFormulaHandoffTest {

	@Rule
	public TemporaryFolder temporaryFolder = new TemporaryFolder();
	private Project project;
	private Sprite sprite;
	private SetXBrick brick;
	private ActivityController<ScriptCanvasActivity> canvasController;
	private ActivityController<FormulaEditor2Activity> editorController;
	private ScriptCanvasView canvas;

	@Before
	public void setUp() throws Exception {
		project = new Project(RuntimeEnvironment.getApplication(), "canvas-handoff-test");
		project.setDirectory(temporaryFolder.newFolder());
		sprite = new Sprite("sprite");
		StartScript script = new StartScript();
		brick = new SetXBrick(2);
		script.addBrick(brick);
		sprite.addScript(script);
		project.getDefaultScene().addSprite(sprite);
		ProjectManager.getInstance().setCurrentProject(project);
		ProjectManager.getInstance().setCurrentSprite(sprite);
		ProjectManager.getInstance().setCurrentlyEditedScene(project.getDefaultScene());
		canvasController = Robolectric.buildActivity(ScriptCanvasActivity.class).setup();
		ViewGroup container = canvasController.get().findViewById(R.id.script_canvas_container);
		canvas = (ScriptCanvasView) container.getChildAt(0);
	}

	@After
	public void tearDown() {
		if (editorController != null) {
			editorController.pause().stop().destroy();
		}
		if (canvasController != null) {
			canvasController.pause().stop().destroy();
		}
		if (project != null) {
			XstreamSerializer.getInstance().saveProject(project);
		}
		ProjectManager.getInstance().resetProjectManager();
	}

	@Test
	public void canvasSnapshotsBeforeLaunchingAndReceivesAdditionTree() throws Exception {
		ScriptCanvasActivity activity = canvasController.get();
		ReflectionHelpers.callInstanceMethod(canvas, "openFormulaEditor2",
				from(FormulaBrick.class, brick), from(Brick.FormulaField.class, X_POSITION));
		assertTrue(canvas.canUndo());
		Intent launch = Shadows.shadowOf(activity).getNextStartedActivityForResult().intent;
		editorController = Robolectric.buildActivity(FormulaEditor2Activity.class, launch).setup();
		FormulaEditor2Activity editor = editorController.get();
		((EditText) editor.findViewById(R.id.formula_editor_edit_field)).setText("2+3");

		editor.onSupportNavigateUp();
		ReflectionHelpers.callInstanceMethod(activity, "onActivityResult", from(int.class, 8899),
				from(int.class, Activity.RESULT_OK), from(Intent.class, Shadows.shadowOf(editor).getResultIntent()));

		Formula formula = brick.getFormulaWithBrickField(X_POSITION);
		assertEquals(OPERATOR, formula.getRoot().getElementType());
		assertEquals(5d, formula.interpretDouble(new Scope(project, sprite, null)), 0d);
	}

	@Test
    public void undoAfterEditorResultRestoresPreEditorFormula() throws Exception {
		ScriptCanvasActivity activity = canvasController.get();
		activity.setActiveEditFormula(brick, X_POSITION);
		Intent result = new Intent().putExtra(FormulaEditor2Activity.EXTRA_RESULT_FORMULA, new Formula(9));
		ReflectionHelpers.callInstanceMethod(activity, "onActivityResult", from(int.class, 8899),
				from(int.class, Activity.RESULT_OK), from(Intent.class, result));

		canvas.undo();

		SetXBrick restored = (SetXBrick) sprite.getScriptList().get(0).getBrickList().get(0);
        assertEquals(2d, restored.getFormulaWithBrickField(X_POSITION).interpretDouble(null), 0d);
    }

    @Test
    public void floatingFormulaFieldCanOpenAndReturnAnEditedTree() throws Exception {
        SetXBrick floating = new SetXBrick(2);
        ScriptCanvasActivity activity = canvasController.get();
        ReflectionHelpers.callInstanceMethod(canvas, "openFormulaEditor2",
                from(FormulaBrick.class, floating), from(Brick.FormulaField.class, X_POSITION));
        Intent launch = Shadows.shadowOf(activity).getNextStartedActivityForResult().intent;
        editorController = Robolectric.buildActivity(FormulaEditor2Activity.class, launch).setup();
        FormulaEditor2Activity editor = editorController.get();

        ((EditText) editor.findViewById(R.id.formula_editor_edit_field)).setText("2+3");
        editor.onSupportNavigateUp();
        ReflectionHelpers.callInstanceMethod(activity, "onActivityResult", from(int.class, 8899),
                from(int.class, Activity.RESULT_OK), from(Intent.class, Shadows.shadowOf(editor).getResultIntent()));

        assertEquals(5d, floating.getFormulaWithBrickField(X_POSITION).interpretDouble(null), 0d);
    }
}
