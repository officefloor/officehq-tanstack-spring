package net.officefloor.hq.app.asof;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;

/** A scratch database for one as-of read: it lives while its keeper connection is open. */
public final class Scratch implements AutoCloseable {

    private final DataSource dataSource;
    private final Connection keeper;

    Scratch(DataSource dataSource, Connection keeper) {
        this.dataSource = dataSource;
        this.keeper = keeper;
    }

    public DataSource dataSource() {
        return dataSource;
    }

    @Override
    public void close() {
        try (Connection c = keeper; Statement st = c.createStatement()) {
            st.execute("SHUTDOWN");
        } catch (SQLException ignored) {
            // Already gone.
        }
    }
}
