package db.migration;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A sheet can add grades of its own: a grade is then a code of one to three capital letters, not
 * only A, B or C. The grade columns were created as VARCHAR(1) with an unnamed check allowing A, B
 * and C only, so each such check is looked up and replaced by one allowing any code of one to three
 * capital letters, and the column is widened. Which grades a sheet has is kept in its settings.
 */
public class V108__grades_added extends BaseJavaMigration {

    private static final String[] TABLES = { "PERSON_GRADE", "RATE", "RATE_VERSION" };

    @Override
    public void migrate(Context context) throws Exception {
        Connection c = context.getConnection();
        for (String table : TABLES) {
            List<String> checks = new ArrayList<>();
            try (Statement s = c.createStatement();
                    ResultSet rs = s.executeQuery("SELECT t.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS t"
                            + " JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS k ON k.CONSTRAINT_SCHEMA = t.CONSTRAINT_SCHEMA"
                            + " AND k.CONSTRAINT_NAME = t.CONSTRAINT_NAME"
                            + " WHERE t.CONSTRAINT_TYPE = 'CHECK' AND UPPER(t.TABLE_NAME) = '" + table + "'"
                            + " AND UPPER(k.CHECK_CLAUSE) LIKE '%GRADE%' AND t.TABLE_SCHEMA = SCHEMA()")) {
                while (rs.next()) {
                    checks.add(rs.getString(1));
                }
            }
            try (Statement s = c.createStatement()) {
                for (String check : checks) {
                    s.execute("ALTER TABLE " + table + " DROP CONSTRAINT \"" + check + "\"");
                }
                s.execute("ALTER TABLE " + table + " ALTER COLUMN grade SET DATA TYPE VARCHAR(3)");
                s.execute("ALTER TABLE " + table + " ALTER COLUMN grade SET NOT NULL");
                s.execute("ALTER TABLE " + table + " ADD CONSTRAINT " + table.toLowerCase()
                        + "_grade_code CHECK (REGEXP_LIKE(grade, '^[A-Z]{1,3}$'))");
            }
        }
    }
}
