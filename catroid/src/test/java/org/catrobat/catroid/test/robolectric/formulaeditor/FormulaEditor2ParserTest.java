package org.catrobat.catroid.test.robolectric.formulaeditor;

import android.content.Context;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.catrobat.catroid.ui.formulaeditor.FormulaEditor2Parser;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.OPERATOR;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.STRING;
import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FormulaEditor2ParserTest {

	private Context context;
	private Scope scope;

	@Before
	public void setUp() {
		context = RuntimeEnvironment.getApplication();
		Project project = new Project(context, "parser-test");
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
	public void additionUsesNativeOperatorTree() throws Exception {
		Formula formula = FormulaEditor2Parser.parse(context, "2+3", scope);

		assertEquals(OPERATOR, formula.getRoot().getElementType());
		assertEquals(5d, formula.interpretDouble(scope), 0d);
	}

	@Test
	public void localizedMultiplicationKeepsPrecedence() throws Exception {
		Formula formula = FormulaEditor2Parser.parse(context, "2 + 3 × 4", scope);

		assertEquals(14d, formula.interpretDouble(scope), 0d);
	}

	@Test
	public void quotedFormulaRemainsString() throws Exception {
		Formula formula = FormulaEditor2Parser.parse(context, "'2+3'", scope);

		assertEquals(STRING, formula.getRoot().getElementType());
		assertEquals("2+3", formula.interpretString(scope));
	}

	@Test
	public void bracketInsideStringIsNotFormulaSyntax() throws Exception {
		Formula formula = FormulaEditor2Parser.parse(context, "'(' ", scope);

		assertEquals("(", formula.interpretString(scope));
	}

	@Test
	public void existingVariableIsParsedAsReference() throws Exception {
		scope.getSprite().addUserVariable(new UserVariable("my score", 2d));

		Formula formula = FormulaEditor2Parser.parse(context, "\"my score\" + 3", scope);

		assertEquals(5d, formula.interpretDouble(scope), 0d);
	}

	@Test
	public void nativeFunctionUsesNativeParameterTokens() throws Exception {
		Formula formula = FormulaEditor2Parser.parse(context, "abs(-5) + 2", scope);

		assertEquals(7d, formula.interpretDouble(scope), 0d);
	}

	@Test(expected = IllegalArgumentException.class)
	public void missingOperandIsRejected() {
		FormulaEditor2Parser.parse(context, "2+", scope);
	}

	@Test(expected = IllegalArgumentException.class)
	public void missingBracketIsRejectedInsteadOfCorrectedSilently() {
		FormulaEditor2Parser.parse(context, "(2+3", scope);
	}

	@Test(expected = IllegalArgumentException.class)
	public void unquotedUnknownTextIsNotAcceptedAsStringFormula() {
		FormulaEditor2Parser.parse(context, "not_a_variable", scope);
	}
}
