package db.migration;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A claim's amount may be negative: a negative amount is a correction of a settled claim. Drops the
 * {@code amount >= 0} check V5 put on the claim table; it was created unnamed, so its generated
 * name is looked up.
 */
public class V25__claim_amount_signed extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        List<String> names = new ArrayList<>();
        try (Statement st = context.getConnection().createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT cc.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc"
                             + " JOIN INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc"
                             + " ON tc.CONSTRAINT_SCHEMA = cc.CONSTRAINT_SCHEMA AND tc.CONSTRAINT_NAME = cc.CONSTRAINT_NAME"
                             + " WHERE UPPER(tc.TABLE_NAME) = 'CLAIM' AND UPPER(cc.CHECK_CLAUSE) LIKE '%AMOUNT%>=%'")) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        if (names.isEmpty()) {
            throw new IllegalStateException("No amount check found on the claim table");
        }
        try (Statement st = context.getConnection().createStatement()) {
            for (String name : names) {
                st.execute("ALTER TABLE claim DROP CONSTRAINT \"" + name + "\"");
            }
        }
    }
}
