package db.migration;

import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A claim's place in its person's list: claims are listed newest first by {@code listed}, which a
 * claim takes from {@code claim_listed_seq} when added and again when moved to another person (so
 * a moved claim is listed first under its new person, whatever its date). Existing claims keep
 * their order: they take their id, and the sequence carries on after the highest.
 */
public class V29__claim_listed extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        long max;
        try (Statement st = context.getConnection().createStatement();
             ResultSet rs = st.executeQuery("SELECT COALESCE(MAX(id), 0) FROM claim")) {
            rs.next();
            max = rs.getLong(1);
        }
        try (Statement st = context.getConnection().createStatement()) {
            st.execute("CREATE SEQUENCE claim_listed_seq START WITH " + (max + 1));
            st.execute("ALTER TABLE claim ADD COLUMN listed BIGINT");
            st.execute("UPDATE claim SET listed = id");
            st.execute("ALTER TABLE claim ALTER COLUMN listed SET NOT NULL");
            st.execute("CREATE INDEX claim_sheet_listed ON claim (sheet_id, listed)");
        }
    }
}
