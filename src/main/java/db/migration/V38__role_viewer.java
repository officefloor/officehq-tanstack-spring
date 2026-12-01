package db.migration;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A third role, viewer, may be given. The original check on a role (clerk or steward) was created
 * unnamed, so it is found by its clause and replaced by a named one that also allows viewer.
 */
public class V38__role_viewer extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        List<String> names = new ArrayList<>();
        try (Statement st = context.getConnection().createStatement();
                ResultSet rs = st.executeQuery("SELECT tc.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc"
                        + " JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc"
                        + " ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME"
                        + " WHERE tc.TABLE_SCHEMA = SCHEMA() AND tc.TABLE_NAME = 'SHEET_ROLE'"
                        + " AND tc.CONSTRAINT_TYPE = 'CHECK' AND UPPER(cc.CHECK_CLAUSE) LIKE '%ROLE%'")) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        try (Statement st = context.getConnection().createStatement()) {
            for (String name : names) {
                st.execute("ALTER TABLE sheet_role DROP CONSTRAINT \"" + name + "\"");
            }
            st.execute("ALTER TABLE sheet_role ADD CONSTRAINT sheet_role_known"
                    + " CHECK (role IN ('clerk', 'steward', 'viewer'))");
        }
    }
}
