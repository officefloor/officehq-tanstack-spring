package db.migration;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.holiday.HolidayService;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A claim now keeps the terms its due-by was fixed with (claim.terms), so its due-by can be worked out
 * again when a holiday is added. For every claim already stored they are recovered as the number of
 * business days (over the sheet's holidays now) after its date up to its due-by.
 */
public class V59__claim_terms extends BaseJavaMigration {

    private record ClaimRow(long id, String sheetId, LocalDate date, LocalDate dueBy) {
    }

    @Override
    public void migrate(Context context) throws Exception {
        var conn = context.getConnection();
        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        List<ClaimRow> claims = new ArrayList<>();
        try (Statement st = conn.createStatement()) {
            st.execute("ALTER TABLE claim ADD COLUMN terms INTEGER");
            try (ResultSet rs = st.executeQuery("SELECT sheet_id, holiday_date FROM holiday")) {
                while (rs.next()) {
                    holidays.computeIfAbsent(rs.getString(1), k -> new HashSet<>())
                            .add(rs.getDate(2).toLocalDate());
                }
            }
            try (ResultSet rs = st.executeQuery("SELECT id, sheet_id, claim_date, due_by FROM claim")) {
                while (rs.next()) {
                    claims.add(new ClaimRow(rs.getLong(1), rs.getString(2), rs.getDate(3).toLocalDate(),
                            rs.getDate(4).toLocalDate()));
                }
            }
        }
        try (PreparedStatement up = conn.prepareStatement("UPDATE claim SET terms = ? WHERE id = ?")) {
            for (ClaimRow c : claims) {
                up.setInt(1, HolidayService.businessDaysBetween(
                        holidays.getOrDefault(c.sheetId(), Set.of()), c.date(), c.dueBy()));
                up.setLong(2, c.id());
                up.addBatch();
            }
            up.executeBatch();
        }
    }
}
