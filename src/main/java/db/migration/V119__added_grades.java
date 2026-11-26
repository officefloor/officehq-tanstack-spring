package db.migration;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Grades can be added to a sheet: a code of one to three capital letters, kept after A, B and C in
 * the sheet's {@code added_grades} (comma separated, in the order added). A grade column is no longer
 * limited to A, B and C: the checks are dropped (the server checks a grade is one of the sheet's) and
 * the columns widened to three letters.
 */
public class V119__added_grades extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection cx = context.getConnection();
        List<String[]> checks = new ArrayList<>();
        try (Statement st = cx.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT tc.TABLE_NAME, tc.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc"
                             + " JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc"
                             + " ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME"
                             + " WHERE tc.CONSTRAINT_TYPE = 'CHECK' AND tc.TABLE_SCHEMA = SCHEMA()"
                             + " AND tc.TABLE_NAME IN ('PERSON', 'PERSON_GRADE', 'RATE')"
                             + " AND UPPER(cc.CHECK_CLAUSE) LIKE '%GRADE%'")) {
            while (rs.next()) {
                checks.add(new String[] {rs.getString(1), rs.getString(2)});
            }
        }
        try (Statement st = cx.createStatement()) {
            for (String[] c : checks) {
                st.execute("ALTER TABLE \"" + c[0] + "\" DROP CONSTRAINT \"" + c[1] + "\"");
            }
            st.execute("ALTER TABLE person ALTER COLUMN grade SET DATA TYPE VARCHAR(3)");
            st.execute("ALTER TABLE person_grade ALTER COLUMN grade SET DATA TYPE VARCHAR(3)");
            st.execute("ALTER TABLE rate ALTER COLUMN grade SET DATA TYPE VARCHAR(3)");
            st.execute("ALTER TABLE sheet ALTER COLUMN default_grade SET DATA TYPE VARCHAR(3)");
            st.execute("ALTER TABLE sheet ALTER COLUMN retired_grades SET DATA TYPE VARCHAR(1000)");
            st.execute("ALTER TABLE sheet ADD COLUMN added_grades VARCHAR(1000)");
        }
    }
}
