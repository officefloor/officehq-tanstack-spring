package db.migration;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A claim's amount may be negative when it is a correction (it names the claim it corrects). The
 * original check (amount 0.00 or more) was created unnamed, so it is found by its clause and
 * replaced by a named one that also allows a correction.
 */
public class V25__claim_amount_correction extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        List<String> names = new ArrayList<>();
        try (Statement st = context.getConnection().createStatement();
                ResultSet rs = st.executeQuery("SELECT tc.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc"
                        + " JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc"
                        + " ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME"
                        + " WHERE tc.TABLE_SCHEMA = SCHEMA() AND tc.TABLE_NAME = 'CLAIM'"
                        + " AND tc.CONSTRAINT_TYPE = 'CHECK' AND UPPER(cc.CHECK_CLAUSE) LIKE '%AMOUNT%'")) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        try (Statement st = context.getConnection().createStatement()) {
            for (String name : names) {
                st.execute("ALTER TABLE claim DROP CONSTRAINT \"" + name + "\"");
            }
            st.execute("ALTER TABLE claim ADD CONSTRAINT claim_amount_or_correction"
                    + " CHECK (amount >= 0 OR corrects IS NOT NULL)");
        }
    }
}
