package org.catrobat.catroid.test.robolectric.bricks;

import org.catrobat.catroid.content.bricks.ChangeVariableBrick;
import org.catrobat.catroid.content.bricks.HideTextBrick;
import org.catrobat.catroid.content.bricks.ListenTcpServerBrick;
import org.catrobat.catroid.content.bricks.ListenUdpBrick;
import org.catrobat.catroid.content.bricks.SetVariableBrick;
import org.catrobat.catroid.content.bricks.ShowTextBrick;
import org.catrobat.catroid.content.bricks.UserVariableBrickInterface;
import org.catrobat.catroid.content.bricks.WhenTcpMessageBrick;
import org.catrobat.catroid.content.bricks.WhenUdpMessageBrick;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.catrobat.catroid.io.XstreamSerializer;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collection;

import static org.junit.Assert.assertSame;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(sdk = 28)
public class VariableSpinnerCompatibilityTest {

	@ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
	public static Collection<Object[]> cases() {
		return Arrays.asList(new Object[][] {
				{"set", new SetVariableBrick()},
				{"change", new ChangeVariableBrick()},
				{"show", new ShowTextBrick()},
				{"hide", new HideTextBrick()},
				{"listen TCP", new ListenTcpServerBrick()},
				{"listen UDP", new ListenUdpBrick()},
				{"when TCP", new WhenTcpMessageBrick()},
				{"when UDP", new WhenUdpMessageBrick()}
		});
	}

	private final UserVariableBrickInterface brick;

	public VariableSpinnerCompatibilityTest(String name, UserVariableBrickInterface brick) {
		this.brick = brick;
	}

	@Test
	public void replacingLegacyVariableDoesNotRequireAnActivityOrPassword() {
		String xml = XstreamSerializer.getInstance().getXstream().toXML(new UserVariable("old"))
				.replace("</userVariable>", "<lockHash>old-hash</lockHash>"
						+ "<lockSalt>old-salt</lockSalt></userVariable>");
		UserVariable legacy = (UserVariable) XstreamSerializer.getInstance().getXstream().fromXML(xml);
		brick.setUserVariable(legacy);
		UserVariable replacement = new UserVariable("new");

		brick.onItemSelected(1234, replacement);

		assertSame(replacement, brick.getUserVariable());
	}
}
