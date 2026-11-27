package net.officefloor.hq.app.history;

import java.time.LocalDate;
import java.util.Optional;

/**
 * The as-of date of the request being served on this thread, while {@link AsOfFilter} answers it from
 * the sheet as it stood then; none for a live request. Lets figures that read other sheets (a parent
 * sheet's rates) read them as of the same date.
 */
public final class AsOfContext {

    private static final ThreadLocal<LocalDate> CURRENT = new ThreadLocal<>();

    private AsOfContext() {
    }

    /** The as-of date of the request being served; none when it is live. */
    public static Optional<LocalDate> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    static void set(LocalDate asOf) {
        CURRENT.set(asOf);
    }

    static void clear() {
        CURRENT.remove();
    }
}
