package db.migration;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A claim may be PENDING: a clerk settled it with a due above the clerk limit, and it waits for a
 * steward to approve it (SETTLED) or reject it (back to OPEN). The status check of V7 was declared
 * inline, so it carries a generated name: find it and replace it with one that allows PENDING.
 */
public class V27__claim_pending extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        try (Statement st = context.getConnection().createStatement()) {
            List<String> names = new ArrayList<>();
            try (ResultSet rs = st.executeQuery("SELECT tc.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc"
                    + " JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc"
                    + " ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME"
                    + " WHERE tc.TABLE_NAME = 'CLAIM' AND tc.CONSTRAINT_TYPE = 'CHECK'"
                    + " AND cc.CHECK_CLAUSE LIKE '%SETTLED%'")) {
                while (rs.next()) {
                    names.add(rs.getString(1));
                }
            }
            for (String name : names) {
                st.execute("ALTER TABLE claim DROP CONSTRAINT \"" + name + "\"");
            }
            st.execute("ALTER TABLE claim ADD CONSTRAINT claim_status_check"
                    + " CHECK (status IN ('DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID'))");
        }
    }
}
