package db.migration;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A crew outlives its lead: when the lead leaves the sheet (is transferred away) the crew stays,
 * with no lead (lead_id null), its members still in it. The foreign key on lead_id was created
 * unnamed, so it is looked up and replaced by one that sets the lead to null.
 */
public class V86__crew_lead_optional extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection c = context.getConnection();
        List<String> keys = new ArrayList<>();
        try (Statement s = c.createStatement();
                ResultSet rs = s.executeQuery("SELECT k.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE k"
                        + " JOIN INFORMATION_SCHEMA.TABLE_CONSTRAINTS t ON t.CONSTRAINT_SCHEMA = k.CONSTRAINT_SCHEMA"
                        + " AND t.CONSTRAINT_NAME = k.CONSTRAINT_NAME"
                        + " WHERE t.CONSTRAINT_TYPE = 'FOREIGN KEY' AND UPPER(k.TABLE_NAME) = 'CREW'"
                        + " AND UPPER(k.COLUMN_NAME) = 'LEAD_ID' AND k.TABLE_SCHEMA = SCHEMA()")) {
            while (rs.next()) {
                keys.add(rs.getString(1));
            }
        }
        try (Statement s = c.createStatement()) {
            for (String key : keys) {
                s.execute("ALTER TABLE crew DROP CONSTRAINT \"" + key + "\"");
            }
            s.execute("ALTER TABLE crew ALTER COLUMN lead_id SET NULL");
            s.execute("ALTER TABLE crew ADD CONSTRAINT crew_lead FOREIGN KEY (lead_id) REFERENCES person (id)"
                    + " ON DELETE SET NULL");
        }
    }
}
