package db.migration;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A claim's amount may now be negative: such a claim is a correction, and names, by number, the
 * settled claim of the same person it corrects (claim.corrects); null for every other claim.
 * The amount's unnamed "never negative" check from V5 is found and dropped.
 */
public class V24__claim_corrects extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        try (Statement st = context.getConnection().createStatement()) {
            List<String> checks = new ArrayList<>();
            try (ResultSet rs = st.executeQuery(
                    "SELECT tc.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc"
                            + " JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc"
                            + " ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME"
                            + " WHERE tc.TABLE_NAME = 'CLAIM' AND tc.CONSTRAINT_TYPE = 'CHECK'"
                            + " AND UPPER(cc.CHECK_CLAUSE) LIKE '%AMOUNT%'")) {
                while (rs.next()) {
                    checks.add(rs.getString(1));
                }
            }
            for (String name : checks) {
                st.execute("ALTER TABLE claim DROP CONSTRAINT \"" + name + "\"");
            }
            st.execute("ALTER TABLE claim ADD COLUMN corrects BIGINT");
        }
    }
}
