package org.catrobat.catroid.content;

import android.util.Log;

import java.util.HashSet;
import java.util.Set;

final class FirebaseSubscription {
	private static final Set<FirebaseSubscription> ACTIVE = new HashSet<>();
	private static volatile long generation;

	private final long owner = generation;
	private Runnable detach;
	private boolean receivedInitial;
	private volatile boolean pending;
	private boolean closed;

	void attach(Runnable removeListener) {
		synchronized (this) {
			synchronized (ACTIVE) {
				if (!closed && owner == generation) {
					detach = removeListener;
					ACTIVE.add(this);
					return;
				}
			}
			closed = true;
			pending = false;
		}
		removeListener.run();
	}

	synchronized void changed() {
		if (closed || owner != generation) {
			return;
		}
		if (receivedInitial) {
			pending = true;
		}
		receivedInitial = true;
	}

	boolean consumeChange() {
		if (!pending || owner != generation) {
			return false;
		}
		synchronized (this) {
			boolean fire = pending;
			pending = false;
			return fire;
		}
	}

	boolean stop() {
		synchronized (this) {
			if (closed) {
				return false;
			}
			closed = true;
			pending = false;
		}
		Runnable remove;
		synchronized (ACTIVE) {
			ACTIVE.remove(this);
			remove = detach;
			detach = null;
		}
		if (remove != null) {
			try {
				remove.run();
			} catch (RuntimeException exception) {
				Log.w("FirebaseSubscription", "Cannot remove listener", exception);
			}
		}
		return owner == generation;
	}

	// A discarded scene backup or clone may no longer be reachable from the stage.
	static void stopAll() {
		FirebaseSubscription[] subscriptions;
		synchronized (ACTIVE) {
			generation++;
			subscriptions = ACTIVE.toArray(new FirebaseSubscription[0]);
			ACTIVE.clear();
		}
		for (FirebaseSubscription subscription : subscriptions) {
			subscription.stop();
		}
	}
}
