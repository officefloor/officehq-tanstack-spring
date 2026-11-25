package net.officefloor.hq.app.column;

import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which columns of the people list each user's screen shows. Every column is shown until the user
 * switches it off; the choice is the user's own (per sheet) and changes no figure, so it is not
 * audited.
 */
@Service
public class ColumnService {

    /** The columns a user may switch off. */
    public static final Set<String> COLUMNS = Set.of("claimed", "due-total", "excess", "statement-count",
            "stated-total", "statement-date", "overdue-count", "overdue-total", "patrons", "backing", "hold",
            "retired", "terms", "contact", "aliases");

    private final HiddenColumnRepository hidden;

    public ColumnService(HiddenColumnRepository hidden) {
        this.hidden = hidden;
    }

    /** The columns {@code user} has switched off on the sheet. */
    @Transactional(readOnly = true)
    public List<String> hidden(String sheetId, String user) {
        return hidden.findBySheetIdAndUserOrderByIdAsc(sheetId, user.strip()).stream()
                .map(HiddenColumn::getColumn).toList();
    }

    /** Shows ({@code shown}) or switches off the column on {@code user}'s screen. */
    @Transactional
    public void choose(String sheetId, String user, String column, boolean shown) {
        if (!COLUMNS.contains(column)) {
            throw new IllegalArgumentException("Unknown column: " + column);
        }
        String by = user.strip();
        var existing = hidden.findBySheetIdAndUserAndColumn(sheetId, by, column);
        if (shown && existing.isPresent()) {
            hidden.delete(existing.get());
            hidden.flush();
        } else if (!shown && existing.isEmpty()) {
            hidden.saveAndFlush(new HiddenColumn(sheetId, by, column));
        }
    }
}
