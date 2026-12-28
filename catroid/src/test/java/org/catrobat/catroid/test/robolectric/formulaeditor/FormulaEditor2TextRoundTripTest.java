package org.catrobat.catroid.test.robolectric.formulaeditor;

import android.content.Context;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.UserDefinedScript;
import org.catrobat.catroid.content.actions.ScriptSequenceAction;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.formulaeditor.Operators;
import org.catrobat.catroid.formulaeditor.UserList;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.catrobat.catroid.ui.formulaeditor.FormulaEditor2Parser;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.COLLISION_FORMULA;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.FUNCTION;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.NUMBER;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.OPERATOR;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.USER_DEFINED_BRICK_INPUT;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.USER_LIST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FormulaEditor2TextRoundTripTest {

	private Context context;
	private Scope scope;

	@Before
	public void setUp() {
		context = RuntimeEnvironment.getApplication();
		Project project = new Project(context, "parser-roundtrip-test");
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
	@Config(qualifiers = "de")
	public void germanDecimalsRoundTripAfterEditingAnotherOperand() throws Exception {
		assertDecimalRoundTrip();
	}

	@Test
	@Config(qualifiers = "fr")
	public void frenchDecimalsRoundTripAfterEditingAnotherOperand() throws Exception {
		assertDecimalRoundTrip();
	}

	@Test
	public void listNameContainingDelimiterRoundTripsWithoutPrefixList() throws Exception {
		assertListRoundTrip("a*b", "*a\\*b*");
	}

	@Test
	public void escapedListNamesKeepIdentityWithPrefixListsPresent() throws Exception {
		scope.getSprite().addUserList(new UserList("a"));
		scope.getSprite().addUserList(new UserList("path"));
		String[][] names = {
				{"items", "*items*"},
				{"a*b", "*a\\*b*"},
				{"path\\\\name", "*path\\\\\\\\name*"},
				{"path\\*name", "*path\\\\\\*name*"},
				{"tail\\", "*tail\\\\*"},
				{"*", "*\\**"}
		};
		for (String[] name : names) {
			assertListRoundTrip(name[0], name[1]);
		}
	}

	@Test
	public void plainListAndMultiplicationRemainDistinct() throws Exception {
		UserList items = new UserList("items");
		items.addListItem(2d);
		scope.getSprite().addUserList(items);

		assertEquals(2d, FormulaEditor2Parser.parse(context, "*items*", scope).interpretDouble(scope), 0d);
		assertEquals(6d, FormulaEditor2Parser.parse(context, "2*3", scope).interpretDouble(scope), 0d);
		assertEquals(4d, FormulaEditor2Parser.parse(context, "2**items*", scope).interpretDouble(scope), 0d);
		assertEquals(6d, FormulaEditor2Parser.parse(context, "*items**3", scope).interpretDouble(scope), 0d);
	}

	@Test(expected = IllegalArgumentException.class)
	public void unknownEscapedListIsNotResolvedToExistingPrefix() {
		scope.getSprite().addUserList(new UserList("a"));

		FormulaEditor2Parser.parse(context, "LIST_ITEM(2, *a\\*missing*)", scope);
	}

	@Test
	public void userDefinedInputsRoundTripWithTheirScriptScope() throws Exception {
		String[][] names = {
				{"speed", "[speed]"},
				{"closing] \\\\ path", "[closing\\] \\\\\\\\ path]"},
				{"tail\\", "[tail\\\\]"}
		};
		for (String[] name : names) {
			UserDefinedScript script = new UserDefinedScript();
			script.setUserDefinedBrickInputs(Collections.<Object>singletonList(new UserVariable(name[0], 2d)));
			Scope inputScope = new Scope(scope.getProject(), scope.getSprite(), new ScriptSequenceAction(script));
			Formula original = new Formula(new FormulaElement(OPERATOR, Operators.PLUS.name(), null,
					new FormulaElement(USER_DEFINED_BRICK_INPUT, name[0], null), new FormulaElement(NUMBER, "1", null)));
			String text = FormulaEditor2Parser.textFor(context, original);
			assertTrue(text.contains(name[1]));

			Formula parsed = FormulaEditor2Parser.parse(context, text.replace("1", "3"), inputScope);

			assertEquals(USER_DEFINED_BRICK_INPUT, parsed.getRoot().leftChild.getElementType());
			assertEquals(name[0], parsed.getRoot().leftChild.getInternTokenList().get(0).getTokenStringValue());
			assertEquals("3", parsed.getRoot().rightChild.getValue());
			assertEquals(5d, parsed.interpretDouble(inputScope), 0d);
			assertEquals(name[0], original.getRoot().leftChild.getInternTokenList().get(0).getTokenStringValue());
		}
	}

	@Test(expected = IllegalArgumentException.class)
	public void userDefinedInputOutsideItsScriptIsRejected() {
		FormulaEditor2Parser.parse(context, "[speed] + 1", scope);
	}

	@Test(expected = IllegalArgumentException.class)
	public void unclosedUserDefinedInputIsRejected() {
		FormulaEditor2Parser.parse(context, "[speed + 1", scope);
	}

	@Test
	public void collisionTargetsRoundTripAsRawNamesWithoutFormulaParsing() {
		String[] names = {"target", "target('x'), [a]* + \\\\path", "", " spaced target "};
		for (String name : names) {
			Formula original = new Formula(new FormulaElement(OPERATOR, Operators.PLUS.name(), null,
					new FormulaElement(COLLISION_FORMULA, name, null), new FormulaElement(NUMBER, "1", null)));
			String text = FormulaEditor2Parser.textFor(context, original);
			assertTrue(text.contains("@collision("));

			Formula parsed = FormulaEditor2Parser.parse(context, text.replace("1", "3"), scope);

			assertEquals(COLLISION_FORMULA, parsed.getRoot().leftChild.getElementType());
			assertEquals(name, parsed.getRoot().leftChild.getInternTokenList().get(0).getTokenStringValue());
			assertEquals("3", parsed.getRoot().rightChild.getValue());
			assertEquals(name, original.getRoot().leftChild.getInternTokenList().get(0).getTokenStringValue());
		}
	}

	@Test(expected = IllegalArgumentException.class)
	public void collisionSyntaxRequiresExactlyOneQuotedTarget() {
		FormulaEditor2Parser.parse(context, "@collision('first', 'second')", scope);
	}

	@Test(expected = IllegalArgumentException.class)
	public void unclosedCollisionIsNotRepairedByNativeParser() {
		FormulaEditor2Parser.parse(context, "@collision('target'", scope);
	}

	private void assertDecimalRoundTrip() throws Exception {
		Formula original = new Formula(new FormulaElement(OPERATOR, Operators.PLUS.name(), null,
				new FormulaElement(NUMBER, "1.5", null), new FormulaElement(NUMBER, "2", null)));
		String text = FormulaEditor2Parser.textFor(context, original);
		assertTrue(text.contains("1.5"));

		Formula parsed = FormulaEditor2Parser.parse(context, text.replace("2", "3"), scope);

		assertEquals(Operators.PLUS.name(), parsed.getRoot().getValue());
		assertEquals("1.5", parsed.getRoot().leftChild.getValue());
		assertEquals("3", parsed.getRoot().rightChild.getValue());
		assertEquals(4.5d, parsed.interpretDouble(scope), 0d);
		Formula function = new Formula(new FormulaElement(FUNCTION, Functions.MIN.name(), null,
				new FormulaElement(NUMBER, "1.5", null), new FormulaElement(NUMBER, "2.5", null)));
		String functionText = FormulaEditor2Parser.textFor(context, function);

		Formula parsedFunction = FormulaEditor2Parser.parse(context, functionText.replace("2.5", "3.5"), scope);

		assertEquals(Functions.MIN.name(), parsedFunction.getRoot().getValue());
		assertEquals("1.5", parsedFunction.getRoot().leftChild.getValue());
		assertEquals("3.5", parsedFunction.getRoot().rightChild.getValue());
		assertEquals(1.5d, parsedFunction.interpretDouble(scope), 0d);
	}

	private void assertListRoundTrip(String name, String renderedName) throws Exception {
		UserList list = new UserList(name);
		list.addListItem("first");
		list.addListItem("second");
		scope.getSprite().addUserList(list);
		Formula original = new Formula(new FormulaElement(FUNCTION, Functions.LIST_ITEM.name(), null,
				new FormulaElement(NUMBER, "1", null), new FormulaElement(USER_LIST, name, null)));
		String text = FormulaEditor2Parser.textFor(context, original);
		assertTrue(text.contains(renderedName));

		Formula parsed = FormulaEditor2Parser.parse(context, text.replace("1", "2"), scope);

		assertEquals(Functions.LIST_ITEM.name(), parsed.getRoot().getValue());
		assertEquals("2", parsed.getRoot().leftChild.getValue());
		assertEquals(USER_LIST, parsed.getRoot().rightChild.getElementType());
		assertEquals(name, parsed.getRoot().rightChild.getInternTokenList().get(0).getTokenStringValue());
		assertEquals("second", parsed.interpretString(scope));
	}
}
