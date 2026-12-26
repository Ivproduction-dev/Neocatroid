package org.catrobat.catroid.content;

import org.junit.After;
import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FirebaseSubscriptionTest {
	@After
	public void tearDown() {
		FirebaseSubscription.stopAll();
	}

	@Test
	public void firstSnapshotIsIgnoredAndChangesCoalesceUntilEvaluation() {
		FirebaseSubscription subscription = new FirebaseSubscription();
		subscription.changed();
		assertFalse(subscription.consumeChange());
		subscription.changed();
		subscription.changed();
		assertTrue(subscription.consumeChange());
		assertFalse(subscription.consumeChange());
	}

	@Test
	public void singleReadCanFinishBeforeTheListenerRegistrationReturns() {
		AtomicInteger removed = new AtomicInteger();
		FirebaseSubscription subscription = new FirebaseSubscription();
		assertTrue(subscription.stop());
		subscription.attach(removed::incrementAndGet);
		assertEquals(1, removed.get());
		assertFalse(subscription.stop());
	}

	@Test
	public void registrationReturningAfterShutdownIsImmediatelyRemoved() {
		AtomicInteger removed = new AtomicInteger();
		FirebaseSubscription late = new FirebaseSubscription();
		FirebaseSubscription.stopAll();
		late.attach(removed::incrementAndGet);
		assertEquals(1, removed.get());
		late.changed();
		late.changed();
		assertFalse(late.consumeChange());
	}

	@Test
	public void shutdownDetachesRemainingListenersOnceAndSuppressesLateCallbacks() {
		AtomicInteger removed = new AtomicInteger();
		FirebaseSubscription first = new FirebaseSubscription();
		FirebaseSubscription second = new FirebaseSubscription();
		first.attach(removed::incrementAndGet);
		second.attach(removed::incrementAndGet);
		first.stop();
		assertEquals(1, removed.get());
		second.changed();
		second.changed();
		FirebaseSubscription.stopAll();
		second.changed();
		second.stop();
		assertEquals(2, removed.get());
		assertFalse(second.consumeChange());
		first.changed();
		first.changed();
		assertFalse(first.consumeChange());
	}
}
