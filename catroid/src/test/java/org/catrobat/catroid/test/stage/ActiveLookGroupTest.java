package org.catrobat.catroid.test.stage;

import com.badlogic.gdx.scenes.scene2d.Action;
import org.catrobat.catroid.content.ActiveLookGroup;
import org.catrobat.catroid.content.Look;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.actions.ScriptSequenceAction;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class ActiveLookGroupTest {
	@Test public void sameTickWakeupRespectsOrderIncludingHiddenActors() {
		ActiveLookGroup group = new ActiveLookGroup();
		Look first = new Sprite("first").look;
		Look last = new Sprite("last").look;
		last.setVisible(false);
		group.addActor(first);
		group.addActor(last);
		group.act(1f);
		StringBuilder log = new StringBuilder();
		ScriptSequenceAction next = mock(ScriptSequenceAction.class);
		when(next.act(1f)).thenAnswer(call -> {
			log.append('b');
			first.addAction(new Action() {
				@Override public boolean act(float delta) { log.append('c'); return true; }
			});
			return true;
		});
		first.addAction(new Action() {
			@Override public boolean act(float delta) {
				log.append('a');
				last.startThread(next);
				return true;
			}
		});
		group.act(1f);
		assertEquals("ab", log.toString());
		group.act(1f);
		assertEquals("abc", log.toString());
	}

	@Test public void insertionWaitsForNextSubstepAndMovingDoesNotStopScripts() {
		ActiveLookGroup group = new ActiveLookGroup();
		Look first = new Sprite("first").look;
		Look clone = new Sprite("clone").look;
		clone.setPosition(100000, 100000);
		StringBuilder log = new StringBuilder();
		clone.addAction(new Action() {
			@Override public boolean act(float delta) { log.append('b'); return false; }
		});
		first.addAction(new Action() {
			@Override public boolean act(float delta) {
				if (clone.getParent() == null) group.addActorBefore(first, clone);
				log.append('a');
				return false;
			}
		});
		group.addActor(first);
		group.act(1f);
		assertEquals("a", log.toString());
		group.act(1f);
		assertEquals("aba", log.toString());
		clone.toFront();
		group.act(1f);
		assertEquals("abaab", log.toString());
	}
}
