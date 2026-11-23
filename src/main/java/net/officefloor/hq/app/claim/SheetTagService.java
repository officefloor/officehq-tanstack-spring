package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Every tag ever used on each sheet, kept when no claim carries it any more. */
@Service
public class SheetTagService {

    private final JdbcTemplate jdbc;

    public SheetTagService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Remember a tag as used on the sheet (within the change's transaction). */
    @Transactional
    public void record(String sheetId, String tag) {
        jdbc.update("MERGE INTO sheet_tag (sheet_id, tag) KEY (sheet_id, tag) VALUES (?, ?)", sheetId, tag);
    }

    /** The sheet's tags, sorted. */
    @Transactional(readOnly = true)
    public List<String> list(String sheetId) {
        return jdbc.queryForList("SELECT tag FROM sheet_tag WHERE sheet_id = ? ORDER BY tag", String.class, sheetId);
    }
}
