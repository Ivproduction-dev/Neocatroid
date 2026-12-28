package org.catrobat.catroid.ui.formulaeditor;

import android.content.Context;

import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.formulaeditor.CustomFormula;
import org.catrobat.catroid.formulaeditor.CustomFormulaManager;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.formulaeditor.InternFormulaParser;
import org.catrobat.catroid.formulaeditor.InternToExternGenerator;
import org.catrobat.catroid.formulaeditor.InternToken;
import org.catrobat.catroid.formulaeditor.InternTokenType;
import org.catrobat.catroid.formulaeditor.Operators;
import org.catrobat.catroid.formulaeditor.Sensors;
import org.catrobat.catroid.formulaeditor.UserDataWrapper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.catrobat.catroid.formulaeditor.InternTokenType.BRACKET_CLOSE;
import static org.catrobat.catroid.formulaeditor.InternTokenType.BRACKET_OPEN;
import static org.catrobat.catroid.formulaeditor.InternTokenType.COLLISION_FORMULA;
import static org.catrobat.catroid.formulaeditor.InternTokenType.FUNCTION_NAME;
import static org.catrobat.catroid.formulaeditor.InternTokenType.FUNCTION_PARAMETERS_BRACKET_CLOSE;
import static org.catrobat.catroid.formulaeditor.InternTokenType.FUNCTION_PARAMETERS_BRACKET_OPEN;
import static org.catrobat.catroid.formulaeditor.InternTokenType.FUNCTION_PARAMETER_DELIMITER;
import static org.catrobat.catroid.formulaeditor.InternTokenType.NUMBER;
import static org.catrobat.catroid.formulaeditor.InternTokenType.OPERATOR;
import static org.catrobat.catroid.formulaeditor.InternTokenType.SENSOR;
import static org.catrobat.catroid.formulaeditor.InternTokenType.STRING;
import static org.catrobat.catroid.formulaeditor.InternTokenType.USER_DEFINED_BRICK_INPUT;
import static org.catrobat.catroid.formulaeditor.InternTokenType.USER_LIST;
import static org.catrobat.catroid.formulaeditor.InternTokenType.USER_VARIABLE;

public final class FormulaEditor2Parser {

	private static final Pattern NUMBER_PATTERN = Pattern.compile(
			"(?:\\d+(?:\\.(?!\\.)\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?");
	private static final Pattern NAME_PATTERN = Pattern.compile("[\\p{L}_][\\p{L}\\p{N}_]*");
	private final Context context;
	private final Scope scope;
	private final Map<String, InternToken> symbols = new HashMap<>();

	private FormulaEditor2Parser(Context context, Scope scope) {
		this.context = context;
		this.scope = scope;
		for (Functions function : Functions.values()) {
			register(function, FUNCTION_NAME);
		}
		for (Sensors sensor : Sensors.values()) {
			register(sensor, SENSOR);
		}
		for (Operators operator : Operators.values()) {
			register(operator, OPERATOR);
		}
		alias("*", Operators.MULT);
		alias("/", Operators.DIVIDE);
		alias("%", Operators.MOD);
		alias("!=", Operators.NOT_EQUAL);
		alias("<>", Operators.NOT_EQUAL);
		alias("<=", Operators.SMALLER_OR_EQUAL);
		alias(">=", Operators.GREATER_OR_EQUAL);
		alias("&&", Operators.LOGICAL_AND);
		alias("||", Operators.LOGICAL_OR);
		alias("!", Operators.LOGICAL_NOT);
		registerCustomFunctions();
	}

	public static Formula parse(Context context, String text, Scope scope) {
		List<InternToken> tokens = new FormulaEditor2Parser(context, scope).tokenize(text);
		InternFormulaParser parser = new InternFormulaParser(tokens);
		FormulaElement tree = parser.parseFormula(scope);
		if (tree == null || parser.getErrorTokenIndex() != InternFormulaParser.PARSER_OK) {
			throw new IllegalArgumentException("Invalid formula");
		}
		return new Formula(tree);
	}

	public static String textFor(Context context, Formula formula) {
		return FormulaEditor2Text.format(context, formula);
	}

	public static String quoteString(String value) {
		return FormulaEditor2Text.quoteString(value);
	}

	private void registerCustomFunctions() {
		List<CustomFormula> custom = CustomFormulaManager.INSTANCE.getFormulas();
		List<String> standardNames = new ArrayList<>(symbols.keySet());
		for (CustomFormula formula : custom) {
			String uniqueName = formula.getUniqueName();
			if (standardNames.stream().noneMatch(name -> name.equalsIgnoreCase(uniqueName))) {
				symbols.put(uniqueName, new InternToken(FUNCTION_NAME, uniqueName));
			}
		}
		for (CustomFormula formula : custom) {
			String displayName = formula.getDisplayName();
			boolean unique = custom.stream().filter(item -> item.getDisplayName().equalsIgnoreCase(displayName)).count() == 1;
			if (unique && symbols.keySet().stream().noneMatch(name -> name.equalsIgnoreCase(displayName))) {
				symbols.put(displayName, new InternToken(FUNCTION_NAME, formula.getUniqueName()));
			}
		}
	}

	private void register(Enum<?> symbol, InternTokenType type) {
		InternToken token = new InternToken(type, symbol.name());
		symbols.put(symbol.name(), token);
		int resource = InternToExternGenerator.getMappedString(symbol.name());
		if (resource > 0) {
			symbols.put(context.getString(resource), token);
		}
	}

	private void alias(String text, Operators operator) {
		symbols.put(text, new InternToken(OPERATOR, operator.name()));
	}

	private List<InternToken> tokenize(String text) {
		List<InternToken> tokens = new ArrayList<>();
		ArrayDeque<InternTokenType> brackets = new ArrayDeque<>();
		List<String> names = new ArrayList<>(symbols.keySet());
		names.sort(Comparator.comparingInt(String::length).reversed());
		int index = 0;
		while (index < text.length()) {
			char character = text.charAt(index);
			if (Character.isWhitespace(character)) {
				index++;
				continue;
			}
			if (text.startsWith(FormulaEditor2DelimitedValue.COLLISION_PREFIX, index)) {
				FormulaEditor2DelimitedValue target = FormulaEditor2DelimitedValue.readCollision(text, index);
				tokens.add(new InternToken(COLLISION_FORMULA, target.value));
				index = target.end;
				continue;
			}
			if (character == '[') {
				FormulaEditor2DelimitedValue input = FormulaEditor2DelimitedValue.readRequired(text, index, ']');
				tokens.add(new InternToken(USER_DEFINED_BRICK_INPUT, input.value));
				index = input.end;
				continue;
			}
			if (character == '\'' || character == '"' || character == '`') {
				FormulaEditor2DelimitedValue quoted = FormulaEditor2DelimitedValue.readRequired(text, index, character);
				InternTokenType type = character == '"' && UserDataWrapper.getUserVariable(quoted.value, scope) != null
						? USER_VARIABLE : STRING;
				if (character == '`') {
					if (CustomFormulaManager.INSTANCE.getFormulaByUniqueName(quoted.value) == null) {
						throw new IllegalArgumentException("Unknown custom formula");
					}
					type = FUNCTION_NAME;
				}
				tokens.add(new InternToken(type, quoted.value));
				index = quoted.end;
				continue;
			}
			if (character == '(') {
				boolean function = !tokens.isEmpty() && tokens.get(tokens.size() - 1).isFunctionName();
				tokens.add(new InternToken(function ? FUNCTION_PARAMETERS_BRACKET_OPEN : BRACKET_OPEN));
				brackets.push(function ? FUNCTION_PARAMETERS_BRACKET_CLOSE : BRACKET_CLOSE);
				index++;
				continue;
			}
			if (character == ')') {
				if (brackets.isEmpty()) {
					throw new IllegalArgumentException("Unexpected bracket");
				}
				tokens.add(new InternToken(brackets.pop()));
				index++;
				continue;
			}
			if (character == ',') {
				tokens.add(new InternToken(FUNCTION_PARAMETER_DELIMITER));
				index++;
				continue;
			}
			Matcher number = NUMBER_PATTERN.matcher(text).region(index, text.length());
			if (number.lookingAt()) {
				String value = number.group();
				tokens.add(new InternToken(NUMBER, value.startsWith(".") ? "0" + value : value));
				index = number.end();
				continue;
			}
			if (character == '*' && expectsOperand(tokens)) {
				FormulaEditor2DelimitedValue list = FormulaEditor2DelimitedValue.read(text, index, '*');
				if (list != null && UserDataWrapper.getUserList(list.value, scope) != null) {
					tokens.add(new InternToken(USER_LIST, list.value));
					index = list.end;
					continue;
				}
			}
			String symbol = findSymbol(text, index, names);
			if (symbol != null) {
				InternToken token = symbols.get(symbol).deepCopy();
				index += symbol.length();
				if (token.isOperator() && Functions.isFunction(token.getTokenStringValue())
						&& text.substring(index).trim().startsWith("(")) {
					token = new InternToken(FUNCTION_NAME, token.getTokenStringValue());
				}
				tokens.add(token);
				continue;
			}
			Matcher name = NAME_PATTERN.matcher(text).region(index, text.length());
			if (name.lookingAt() && UserDataWrapper.getUserVariable(name.group(), scope) != null) {
				tokens.add(new InternToken(USER_VARIABLE, name.group()));
				index = name.end();
				continue;
			}
			throw new IllegalArgumentException("Unknown formula token at " + index);
		}
		if (!brackets.isEmpty()) {
			throw new IllegalArgumentException("Unclosed bracket");
		}
		return tokens;
	}

	private String findSymbol(String text, int index, List<String> names) {
		for (String name : names) {
			int end = index + name.length();
			if (!name.isEmpty() && text.regionMatches(true, index, name, 0, name.length())
					&& (end == text.length() || !isNameCharacter(name.charAt(name.length() - 1))
						|| !isNameCharacter(text.charAt(end)))) {
				InternToken token = symbols.get(name);
				if (token.isFunctionName() && CustomFormulaManager.INSTANCE
						.getFormulaByUniqueName(token.getTokenStringValue()) != null && !text.startsWith(name, index)) {
					continue;
				}
				return name;
			}
		}
		return null;
	}

	private boolean isNameCharacter(char character) {
		return Character.isLetterOrDigit(character) || character == '_';
	}

	private boolean expectsOperand(List<InternToken> tokens) {
		if (tokens.isEmpty()) {
			return true;
		}
		InternToken last = tokens.get(tokens.size() - 1);
		return last.isOperator() || last.isFunctionParameterBracketOpen() || last.isFunctionParameterDelimiter()
				|| last.getInternTokenType() == BRACKET_OPEN;
	}
}
