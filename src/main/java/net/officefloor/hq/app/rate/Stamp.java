package net.officefloor.hq.app.rate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A strictly increasing stamp of when something happened: the wall clock in microseconds since the
 * epoch, never repeating or going back. Claims are stamped when added and forward-only rates when
 * saved, so whether a claim was added after a rate was saved is a comparison of their stamps.
 */
public final class Stamp {

    private static final AtomicLong LAST = new AtomicLong();

    private Stamp() {
    }

    /** The next stamp: now, or one past the last one given out when the clock has not moved on. */
    public static long next() {
        long now = ChronoUnit.MICROS.between(Instant.EPOCH, Instant.now());
        return LAST.updateAndGet(last -> Math.max(last + 1, now));
    }

    /** Whether something stamped {@code added} (null: before every stamp) comes after a rate's
     *  forward-only stamp ({@code forwardAfter}; null: the rate applies to everything). */
    public static boolean after(Long added, Long forwardAfter) {
        return forwardAfter == null || (added != null && added > forwardAfter);
    }
}
