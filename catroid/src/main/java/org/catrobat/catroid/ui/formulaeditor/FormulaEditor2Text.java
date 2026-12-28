package org.catrobat.catroid.ui.formulaeditor;

import android.content.Context;

import org.catrobat.catroid.formulaeditor.CustomFormulaManager;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.InternToExternGenerator;
import org.catrobat.catroid.formulaeditor.InternToken;

import java.util.ArrayList;
import java.util.List;

import static org.catrobat.catroid.formulaeditor.InternTokenType.USER_DEFINED_BRICK_INPUT;

final class FormulaEditor2Text {

	private FormulaEditor2Text() {
	}

	static String format(Context context, Formula formula) {
		InternToExternGenerator generator = new InternToExternGenerator(context);
		List<InternToken> tokens = new ArrayList<>();
		StringBuilder text = new StringBuilder();
		for (InternToken source : formula.getRoot().getInternTokenList()) {
			String literal = literalFor(source);
			if (literal != null) {
				appendTokens(text, generator, tokens);
				text.append(' ').append(literal).append(' ');
				continue;
			}
			InternToken token = source.deepCopy();
			if (token.isString() || token.isUserVariable()) {
				token.setTokenStringValue(escape(token.getTokenStringValue(), token.isString() ? '\'' : '"'));
			} else if (token.isUserList() || token.getInternTokenType() == USER_DEFINED_BRICK_INPUT) {
				token.setTokenStringValue(escape(token.getTokenStringValue(), token.isUserList() ? '*' : ']'));
			}
			tokens.add(token);
		}
		appendTokens(text, generator, tokens);
		return text.toString().trim();
	}

	static String quoteString(String value) {
		return "'" + escape(value, '\'') + "'";
	}

	private static String literalFor(InternToken token) {
		String value = token.getTokenStringValue();
		switch (token.getInternTokenType()) {
			case NUMBER:
				return value;
			case COLLISION_FORMULA:
				return FormulaEditor2DelimitedValue.COLLISION_PREFIX + quoteString(value) + ")";
			case FUNCTION_NAME:
				return CustomFormulaManager.INSTANCE.getFormulaByUniqueName(value) == null
						? null : "`" + escape(value, '`') + "`";
			default:
				return null;
		}
	}

	private static String escape(String value, char quote) {
		return value.replace("\\", "\\\\").replace(String.valueOf(quote), "\\" + quote);
	}

	private static void appendTokens(StringBuilder text, InternToExternGenerator generator, List<InternToken> tokens) {
		if (!tokens.isEmpty()) {
			generator.generateExternStringAndMapping(tokens);
			text.append(generator.getGeneratedExternFormulaString());
			tokens.clear();
		}
	}
}
