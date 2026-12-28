package org.catrobat.catroid.test.robolectric.bricks;

import org.catrobat.catroid.content.bricks.SetXBrick;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.Operators;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.catrobat.catroid.content.bricks.Brick.BrickField.X_POSITION;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.NUMBER;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.OPERATOR;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FormulaBrickSnapshotTest {

	@Test
	public void changingCloneDoesNotReplaceOriginalRecoveryFormula() throws Exception {
		SetXBrick original = new SetXBrick(2);
		SetXBrick clone = (SetXBrick) original.clone();

		clone.setFormulaWithBrickField(X_POSITION, new Formula(9));
		original.getFormulaMap().remove(X_POSITION);

		assertEquals(2d, original.getFormulaWithBrickField(X_POSITION).interpretDouble(null), 0d);
	}

	@Test
	public void cloneRecoveryFormulaDoesNotShareOriginalTree() throws Exception {
		SetXBrick original = new SetXBrick(new Formula(new FormulaElement(OPERATOR,
				Operators.PLUS.name(), null, new FormulaElement(NUMBER, "2", null),
				new FormulaElement(NUMBER, "3", null))));
		SetXBrick clone = (SetXBrick) original.clone();

		original.getFormulaWithBrickField(X_POSITION).getRoot().leftChild.setValue("8");
		clone.getFormulaMap().remove(X_POSITION);

		assertEquals(5d, clone.getFormulaWithBrickField(X_POSITION).interpretDouble(null), 0d);
		assertNotSame(original.getFormulaWithBrickField(X_POSITION).getRoot(),
				clone.getFormulaWithBrickField(X_POSITION).getRoot());
	}
}
