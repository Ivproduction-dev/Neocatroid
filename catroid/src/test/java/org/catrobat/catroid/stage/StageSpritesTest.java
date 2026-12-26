package org.catrobat.catroid.stage;

import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.actions.ScriptSequenceAction;
import org.catrobat.catroid.content.eventids.BroadcastEventId;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.mockito.Mockito.mock;

public class StageSpritesTest {
	private Sprite cloneNamed(String name) {
		Sprite sprite = new Sprite(name);
		sprite.isClone = true;
		return sprite;
	}

	@Test public void countsBothExactNamesAndSingleSuffixWithoutCountingTwice() {
		Sprite original = new Sprite("cat");
		Sprite named = cloneNamed("cat");
		StageSprites sprites = new StageSprites(Arrays.asList(original, named, cloneNamed("cat-c1")));
		sprites.add(cloneNamed("cat-c1-c2"));
		sprites.add(cloneNamed("cat-c3\r\n"));
		assertEquals(2, sprites.cloneCount("cat"));
		assertEquals(2, sprites.cloneCount("cat-c1"));
		assertEquals(1, sprites.cloneCount("cat\r\n"));
		named.setName("other");
		assertEquals(1, sprites.cloneCount("cat"));
		assertEquals(1, sprites.cloneCount("other"));
		sprites.removeClones();
		assertEquals(0, sprites.cloneCount("cat"));
		assertEquals(Collections.singletonList(original), sprites);
	}

	@Test public void broadcastsUseStageOrderAndKeepCurrentDeliveryStable() {
		Sprite first = new Sprite("first");
		Sprite last = cloneNamed("last");
		BroadcastEventId id = new BroadcastEventId("go");
		first.getIdToEventThreadMap().put(id, mock(ScriptSequenceAction.class));
		first.getIdToEventThreadMap().put(id, mock(ScriptSequenceAction.class));
		last.getIdToEventThreadMap().put(id, mock(ScriptSequenceAction.class));
		StageSprites sprites = new StageSprites(Arrays.asList(first, new Sprite("other")));
		assertEquals(Collections.singletonList(first), sprites.receiversFor(id));
		sprites.add(last);
		Iterator<Sprite> previous = sprites.iterator();
		Iterator<Sprite> targets = sprites.receiversFor(new BroadcastEventId("go")).iterator();
		sprites.remove(first);
		assertSame(first, previous.next());
		assertSame(first, targets.next());
		assertSame(last, targets.next());
		assertFalse(targets.hasNext());
		assertEquals(Collections.singletonList(last), sprites.receiversFor(id));
	}
}
