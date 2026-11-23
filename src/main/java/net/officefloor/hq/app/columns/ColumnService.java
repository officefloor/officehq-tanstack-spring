package net.officefloor.hq.app.columns;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Which people-list columns each user's screen shows on a sheet. It only changes what that user
 *  sees, so it is never audited, and any signed-in user may choose their own. */
@Service
public class ColumnService {

    private final HiddenColumnRepository hidden;

    public ColumnService(HiddenColumnRepository hidden) {
        this.hidden = hidden;
    }

    /** The columns the user has switched off on the sheet, in the list's order. */
    @Transactional(readOnly = true)
    public List<String> hiddenOf(String sheetId, String user) {
        List<String> names = hidden.findBySheetIdAndUserName(sheetId, user).stream()
                .map(HiddenColumn::getColumnName).toList();
        return PeopleColumns.ALL.stream().filter(names::contains).toList();
    }

    /** Switch a column on or off for the user on the sheet; an unknown column is refused. */
    @Transactional
    public List<String> set(String sheetId, String user, String column, boolean shown) {
        if (!PeopleColumns.ALL.contains(column)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown column");
        }
        var row = hidden.findBySheetIdAndUserNameAndColumnName(sheetId, user, column);
        if (shown) {
            row.ifPresent(r -> {
                hidden.delete(r);
                hidden.flush();
            });
        } else if (row.isEmpty()) {
            hidden.saveAndFlush(new HiddenColumn(sheetId, user, column));
        }
        return hiddenOf(sheetId, user);
    }
}
