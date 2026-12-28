package org.catrobat.catroid.test.content.bricks;

import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.StartScript;
import org.catrobat.catroid.content.actions.ScriptSequenceAction;
import org.catrobat.catroid.content.actions.StopAllSoundsAction;
import org.catrobat.catroid.content.actions.Sound_StopAllAction;
import org.catrobat.catroid.content.bricks.StopAllSoundsBrick;
import org.catrobat.catroid.io.XstreamSerializer;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StopAllSoundsCompatibilityTest {

	@Test
	public void missingReplayModeKeepsOriginalStopAction() {
		String xml = XstreamSerializer.getInstance().getXstream()
				.toXML(new StopAllSoundsBrick(StopAllSoundsBrick.MODE_WAIT_3_SECONDS))
				.replaceAll("(?s)<replayMode>.*?</replayMode>", "");
		StopAllSoundsBrick brick = restore(xml);
		ScriptSequenceAction sequence = new ScriptSequenceAction(new StartScript());

		brick.addActionToSequence(new Sprite("sound"), sequence);

		assertTrue(sequence.getActions().first() instanceof StopAllSoundsAction);
	}

	@Test
	public void explicitReplayWaitSurvivesRoundTrip() {
		StopAllSoundsBrick brick = restore(XstreamSerializer.getInstance().getXstream()
				.toXML(new StopAllSoundsBrick(StopAllSoundsBrick.MODE_WAIT_3_SECONDS)));
		ScriptSequenceAction sequence = new ScriptSequenceAction(new StartScript());

		brick.addActionToSequence(new Sprite("sound"), sequence);

		assertEquals(StopAllSoundsBrick.MODE_WAIT_3_SECONDS, brick.getReplayMode());
		assertTrue(sequence.getActions().first() instanceof Sound_StopAllAction);
	}

	@Test
	public void explicitNeverReplaySurvivesRoundTrip() {
		StopAllSoundsBrick brick = restore(XstreamSerializer.getInstance().getXstream()
				.toXML(new StopAllSoundsBrick(StopAllSoundsBrick.MODE_NEVER_REPLAY)));

		assertEquals(StopAllSoundsBrick.MODE_NEVER_REPLAY, brick.getReplayMode());
	}

	private StopAllSoundsBrick restore(String brickXml) {
		String xml = "<org.catrobat.catroid.content.Sprite><scriptList>"
				+ "<org.catrobat.catroid.content.StartScript><brickList>" + brickXml
				+ "</brickList></org.catrobat.catroid.content.StartScript></scriptList>"
				+ "<lookList/><soundList/></org.catrobat.catroid.content.Sprite>";
		Sprite sprite = (Sprite) XstreamSerializer.getInstance().getXstream().fromXML(xml);
		return (StopAllSoundsBrick) sprite.getScriptList().get(0).getBrickList().get(0);
	}
}
