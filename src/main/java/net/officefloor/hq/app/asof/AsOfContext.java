package net.officefloor.hq.app.asof;

import javax.sql.DataSource;

/** The scratch database the current request reads the sheet as of a date from; none for the store itself. */
public final class AsOfContext {

    private static final ThreadLocal<DataSource> CURRENT = new ThreadLocal<>();

    private AsOfContext() {}

    public static DataSource current() {
        return CURRENT.get();
    }

    /** Whether the current request is reading the sheet as of a date (it then changes nothing). */
    public static boolean active() {
        return CURRENT.get() != null;
    }

    static void set(DataSource scratch) {
        CURRENT.set(scratch);
    }

    static void clear() {
        CURRENT.remove();
    }
}
