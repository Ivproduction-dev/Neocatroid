package org.catrobat.catroid.ui.formulaeditor;

final class FormulaEditor2DelimitedValue {

	static final String COLLISION_PREFIX = "@collision(";
	final String value;
	final int end;

	private FormulaEditor2DelimitedValue(String value, int end) {
		this.value = value;
		this.end = end;
	}

	static FormulaEditor2DelimitedValue read(String text, int index, char delimiter) {
		StringBuilder value = new StringBuilder();
		int end = index + 1;
		while (end < text.length()) {
			char next = text.charAt(end++);
			if (next == delimiter) {
				return new FormulaEditor2DelimitedValue(value.toString(), end);
			}
			if (next == '\\' && end < text.length()
					&& (text.charAt(end) == delimiter || text.charAt(end) == '\\')) {
				next = text.charAt(end++);
			}
			value.append(next);
		}
		return null;
	}

	static FormulaEditor2DelimitedValue readRequired(String text, int index, char delimiter) {
		FormulaEditor2DelimitedValue parsed = read(text, index, delimiter);
		if (parsed == null) {
			throw new IllegalArgumentException("Unclosed formula literal");
		}
		return parsed;
	}

	static FormulaEditor2DelimitedValue readCollision(String text, int index) {
		int start = skipWhitespace(text, index + COLLISION_PREFIX.length());
		if (start == text.length() || (text.charAt(start) != '\'' && text.charAt(start) != '"')) {
			throw new IllegalArgumentException("Expected quoted collision target");
		}
		FormulaEditor2DelimitedValue target = readRequired(text, start, text.charAt(start));
		int close = skipWhitespace(text, target.end);
		if (close == text.length() || text.charAt(close) != ')') {
			throw new IllegalArgumentException("Expected collision closing bracket");
		}
		return new FormulaEditor2DelimitedValue(target.value, close + 1);
	}

	private static int skipWhitespace(String text, int index) {
		while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
			index++;
		}
		return index;
	}
}
