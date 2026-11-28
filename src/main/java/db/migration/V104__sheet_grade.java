package db.migration;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Grades can be added to a sheet: besides A, B and C, a sheet holds the grades added to it, each a code
 * of one to three capital letters. The grade columns of rates and people's grades are no longer held
 * to A, B or C: their checks are dropped and they are widened to hold any grade's code.
 */
public class V104__sheet_grade extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection db = context.getConnection();
        for (String table : List.of("RATE", "PERSON_GRADE")) {
            List<String> checks = new ArrayList<>();
            try (Statement s = db.createStatement();
                    ResultSet rs = s.executeQuery("SELECT tc.CONSTRAINT_NAME, cc.CHECK_CLAUSE"
                            + " FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc"
                            + " JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc"
                            + " ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME"
                            + " WHERE tc.TABLE_NAME = '" + table + "' AND tc.CONSTRAINT_TYPE = 'CHECK'")) {
                while (rs.next()) {
                    if (rs.getString(2).toUpperCase().contains("GRADE")) {
                        checks.add(rs.getString(1));
                    }
                }
            }
            try (Statement s = db.createStatement()) {
                for (String c : checks) {
                    s.execute("ALTER TABLE " + table + " DROP CONSTRAINT \"" + c + "\"");
                }
                s.execute("ALTER TABLE " + table + " ALTER COLUMN grade SET DATA TYPE VARCHAR(10)");
            }
        }
        try (Statement s = db.createStatement()) {
            s.execute("CREATE TABLE sheet_grade ("
                    + " id BIGINT AUTO_INCREMENT PRIMARY KEY,"
                    + " sheet_id VARCHAR(100) NOT NULL REFERENCES sheet (id),"
                    + " grade VARCHAR(10) NOT NULL,"
                    + " CONSTRAINT sheet_grade_unique UNIQUE (sheet_id, grade))");
        }
    }
}
