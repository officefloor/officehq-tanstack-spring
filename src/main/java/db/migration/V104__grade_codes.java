package db.migration;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/** Grades are codes of one to three capital letters, no longer only A, B or C: every column holding a grade is widened
 *  and the checks limiting it to A, B or C are dropped. (The checks were declared without names, so they are found by
 *  what they check.) */
public class V104__grade_codes extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        try (Statement st = context.getConnection().createStatement()) {
            List<String[]> checks = new ArrayList<>();
            try (ResultSet rs = st.executeQuery(
                    "SELECT tc.TABLE_NAME, tc.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc"
                            + " JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc"
                            + " ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME"
                            + " WHERE tc.CONSTRAINT_TYPE = 'CHECK' AND tc.TABLE_SCHEMA = SCHEMA()"
                            + " AND UPPER(cc.CHECK_CLAUSE) LIKE '%GRADE%'")) {
                while (rs.next()) checks.add(new String[]{rs.getString(1), rs.getString(2)});
            }
            for (String[] c : checks) {
                st.execute("ALTER TABLE \"" + c[0] + "\" DROP CONSTRAINT \"" + c[1] + "\"");
            }
            List<String> tables = new ArrayList<>();
            try (ResultSet rs = st.executeQuery(
                    "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = SCHEMA()"
                            + " AND COLUMN_NAME = 'GRADE' AND CHARACTER_MAXIMUM_LENGTH < 3")) {
                while (rs.next()) tables.add(rs.getString(1));
            }
            for (String t : tables) {
                st.execute("ALTER TABLE \"" + t + "\" ALTER COLUMN GRADE SET DATA TYPE VARCHAR(3)");
            }
        }
    }
}
