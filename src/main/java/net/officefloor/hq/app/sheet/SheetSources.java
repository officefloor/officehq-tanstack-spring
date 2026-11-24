package net.officefloor.hq.app.sheet;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** The sheet each cloned sheet was cloned from (kept in {@code sheet_source}, outside the sheet's history). */
@Component
public class SheetSources {

    private final JdbcTemplate jdbc;

    public SheetSources(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The id of the sheet the sheet was cloned from; null when it was not cloned. */
    public String sourceOf(String sheetId) {
        List<String> found = jdbc.queryForList("SELECT source_ref FROM sheet_source WHERE sheet_ref = ?",
                String.class, sheetId);
        return found.isEmpty() ? null : found.get(0);
    }
}
