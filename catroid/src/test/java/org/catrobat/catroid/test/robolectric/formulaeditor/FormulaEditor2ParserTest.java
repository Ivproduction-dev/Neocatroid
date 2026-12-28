package org.catrobat.catroid.test.robolectric.formulaeditor;

import android.content.Context;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.CustomFormula;
import org.catrobat.catroid.formulaeditor.CustomFormulaManager;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.formulaeditor.InternTokenType;
import org.catrobat.catroid.formulaeditor.Operators;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.catrobat.catroid.ui.formulaeditor.FormulaEditor2Parser;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.OPERATOR;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.STRING;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FormulaEditor2ParserTest {

	private Context context;
	private Scope scope;
	private List<CustomFormula> originalCustomFormulas;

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
		originalCustomFormulas = new ArrayList<>(CustomFormulaManager.INSTANCE.getFormulas());
		CustomFormulaManager.INSTANCE.getFormulas().clear();
	}

	@After
	public void tearDown() {
		CustomFormulaManager.INSTANCE.getFormulas().clear();
		CustomFormulaManager.INSTANCE.getFormulas().addAll(originalCustomFormulas);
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

	@Test
	public void editingAnotherArgumentPreservesQuotesAndBackslashes() throws Exception {
		String value = "it's \\\\ a path";
		Formula original = new Formula(new FormulaElement(FormulaElement.ElementType.FUNCTION,
				Functions.JOIN.name(), null, new FormulaElement(STRING, value, null),
				new FormulaElement(STRING, "x", null)));
		String text = FormulaEditor2Parser.textFor(context, original).replace("'x'", "'y'");

		Formula edited = FormulaEditor2Parser.parse(context, text, scope);

		assertEquals(value + "y", edited.interpretString(scope));
		assertEquals(value, original.getRoot().leftChild.getValue());
	}

	@Test
	public void quotedVariableNamesRoundTripWithoutChangingIdentity() throws Exception {
		String name = "my \"score\"\\\\path";
		scope.getSprite().addUserVariable(new UserVariable(name, 2d));
		Formula original = new Formula(new FormulaElement(OPERATOR, Operators.PLUS.name(), null,
				new FormulaElement(FormulaElement.ElementType.USER_VARIABLE, name, null),
				new FormulaElement(FormulaElement.ElementType.NUMBER, "3", null)));

		Formula parsed = FormulaEditor2Parser.parse(context, FormulaEditor2Parser.textFor(context, original), scope);

		assertEquals(5d, parsed.interpretDouble(scope), 0d);
		assertEquals(name, parsed.getRoot().leftChild.getValue());
	}

	@Test
	public void customFunctionArgumentCanBeEditedByDisplayOrUniqueName() {
		CustomFormula custom = new CustomFormula("compat_numeric", "my custom number", 1,
				Collections.singletonList("2"), Collections.singletonList(InternTokenType.NUMBER),
				"compatFn", "test-lib");
		CustomFormulaManager.INSTANCE.addFormula(custom);
		Formula original = new Formula(new FormulaElement(FormulaElement.ElementType.FUNCTION,
				custom.getUniqueName(), null, new FormulaElement(FormulaElement.ElementType.NUMBER, "2", null), null));
		String edited = FormulaEditor2Parser.textFor(context, original).replace("2", "3");

		Formula displayParsed = FormulaEditor2Parser.parse(context, edited, scope);
		Formula uniqueParsed = FormulaEditor2Parser.parse(context, "compat_numeric(4)", scope);
		Formula aliasParsed = FormulaEditor2Parser.parse(context, "my custom number(5)", scope);

		assertEquals(custom.getUniqueName(), displayParsed.getRoot().getValue());
		assertEquals("3", displayParsed.getRoot().leftChild.getValue());
		assertEquals(custom.getUniqueName(), uniqueParsed.getRoot().getValue());
		assertEquals("4", uniqueParsed.getRoot().leftChild.getValue());
		assertEquals(custom.getUniqueName(), aliasParsed.getRoot().getValue());
		assertEquals("5", aliasParsed.getRoot().leftChild.getValue());
	}

	@Test
	public void duplicateDisplayNamesKeepTheEditedFunctionIdentity() {
		registerCustom("first_numeric", "shared function");
		CustomFormula second = registerCustom("second_numeric", "shared function");
		Formula original = new Formula(new FormulaElement(FormulaElement.ElementType.FUNCTION,
				second.getUniqueName(), null, new FormulaElement(FormulaElement.ElementType.NUMBER, "2", null), null));
		String edited = FormulaEditor2Parser.textFor(context, original).replace("2", "3");

		Formula parsed = FormulaEditor2Parser.parse(context, edited, scope);

		assertEquals(second.getUniqueName(), parsed.getRoot().getValue());
		assertEquals("3", parsed.getRoot().leftChild.getValue());
	}

	@Test(expected = IllegalArgumentException.class)
	public void ambiguousCustomDisplayNameIsRejected() {
		registerCustom("first_numeric", "shared function");
		registerCustom("second_numeric", "shared function");

		FormulaEditor2Parser.parse(context, "shared function(3)", scope);
	}

	@Test
	public void customUniqueNamesRemainCaseSensitive() {
		registerCustom("CustomNumeric", "first function");
		registerCustom("customnumeric", "second function");

		for (String quote : new String[] {"", "`"}) {
			Formula upper = FormulaEditor2Parser.parse(context, quote + "CustomNumeric" + quote + "(3)", scope);
			Formula lower = FormulaEditor2Parser.parse(context, quote + "customnumeric" + quote + "(3)", scope);

			assertEquals("CustomNumeric", upper.getRoot().getValue());
			assertEquals("customnumeric", lower.getRoot().getValue());
		}
	}

	@Test
	@Config(qualifiers = "en")
	public void customIdentifierCannotReplaceLocalizedBuiltin() {
		registerCustom("sine", "custom sine");
		registerCustom("SiNe", "another custom sine");
		String text = FormulaEditor2Parser.textFor(context, numericFunction(Functions.SIN.name(), "2"));
		assertTrue(text.contains("sine"));

		for (String argument : new String[] {"2", "3"}) {
			Formula parsed = FormulaEditor2Parser.parse(context, text.replace("2", argument), scope);
			assertEquals(FormulaElement.ElementType.FUNCTION, parsed.getRoot().getElementType());
			assertEquals(Functions.SIN.name(), parsed.getRoot().getValue());
			assertEquals(argument, parsed.getRoot().leftChild.getValue());
		}
		assertEquals(Functions.SIN.name(), FormulaEditor2Parser.parse(context, "SINE(4)", scope).getRoot().getValue());
	}

	@Test
	public void quotedCustomIdentifiersRoundTripAfterArgumentEdit() {
		String[][] identifiers = {
				{"sine", "`sine`"},
				{"SiNe", "`SiNe`"},
				{"*", "`*`"},
				{"3d_distance", "`3d_distance`"},
				{"my '\" / \\ `distance", "`my '\" / \\\\ \\`distance`"},
				{"", "``"},
				{" spaced name ", "` spaced name `"}
		};
		for (String[] identifier : identifiers) {
			registerCustom(identifier[0], "custom number");
			String text = FormulaEditor2Parser.textFor(context, numericFunction(identifier[0], "2"));
			assertTrue(text.contains(identifier[1]));

			Formula parsed = FormulaEditor2Parser.parse(context, text.replace("2", "3"), scope);

			assertEquals(FormulaElement.ElementType.FUNCTION, parsed.getRoot().getElementType());
			assertEquals(identifier[0], parsed.getRoot().getInternTokenList().get(0).getTokenStringValue());
			assertEquals("3", parsed.getRoot().leftChild.getValue());
		}
	}

	@Test(expected = IllegalArgumentException.class)
	public void quotedCustomIdentifierWithDifferentCaseIsRejected() {
		registerCustom("CustomNumeric", "custom number");

		FormulaEditor2Parser.parse(context, "`CUSTOMNUMERIC`(3)", scope);
	}

	@Test(expected = IllegalArgumentException.class)
	public void quotedBuiltinIsNotAcceptedAsCustomIdentifier() {
		FormulaEditor2Parser.parse(context, "`SIN`(3)", scope);
	}

	@Test(expected = IllegalArgumentException.class)
	public void unclosedCustomIdentifierIsRejected() {
		registerCustom("compat_numeric", "custom number");

		FormulaEditor2Parser.parse(context, "`compat_numeric(3)", scope);
	}

	private Formula numericFunction(String name, String value) {
		return new Formula(new FormulaElement(FormulaElement.ElementType.FUNCTION, name, null,
				new FormulaElement(FormulaElement.ElementType.NUMBER, value, null), null));
	}

	private CustomFormula registerCustom(String uniqueName, String displayName) {
		CustomFormula custom = new CustomFormula(uniqueName, displayName, 1,
				Collections.singletonList("2"), Collections.singletonList(InternTokenType.NUMBER),
				"compatFn", "test-lib");
		CustomFormulaManager.INSTANCE.addFormula(custom);
		return custom;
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
