package db.migration;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A claim may be PENDING: a clerk settled it above the clerk limit and it awaits a steward. Replaces
 * the status check V7 put on the claim table (created unnamed, so its generated name is looked up)
 * with one that allows PENDING.
 */
public class V28__claim_pending extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        List<String> names = new ArrayList<>();
        try (Statement st = context.getConnection().createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT cc.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc"
                             + " JOIN INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc"
                             + " ON tc.CONSTRAINT_SCHEMA = cc.CONSTRAINT_SCHEMA AND tc.CONSTRAINT_NAME = cc.CONSTRAINT_NAME"
                             + " WHERE UPPER(tc.TABLE_NAME) = 'CLAIM' AND UPPER(cc.CHECK_CLAUSE) LIKE '%STATUS%'"
                             + " AND UPPER(cc.CHECK_CLAUSE) LIKE '%DRAFT%'")) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        if (names.isEmpty()) {
            throw new IllegalStateException("No status check found on the claim table");
        }
        try (Statement st = context.getConnection().createStatement()) {
            for (String name : names) {
                st.execute("ALTER TABLE claim DROP CONSTRAINT \"" + name + "\"");
            }
            st.execute("ALTER TABLE claim ADD CONSTRAINT claim_status_check"
                    + " CHECK (status IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID'))");
        }
    }
}
