package net.officefloor.hq.app.session;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.TreeSet;

/**
 * The people-list columns the signed-in user has switched off on their screen, per sheet: read
 * them (none unless chosen) and save them. A screen preference: it changes no figure, is open to a
 * viewer and on an archived sheet, and writes no audit record.
 */
@RestController
@RequestMapping("/api/session/columns")
public class ColumnsController {

    private final CurrentUser currentUser;
    private final UserHiddenColumnRepository columns;

    public ColumnsController(CurrentUser currentUser, UserHiddenColumnRepository columns) {
        this.currentUser = currentUser;
        this.columns = columns;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ColumnsView get(@RequestParam String sheet, HttpSession session) {
        String user = currentUser.require(session);
        return view(sheet, user);
    }

    @PutMapping
    @Transactional
    public ColumnsView save(@RequestParam String sheet, @Valid @RequestBody ColumnsRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        columns.deleteBySheetIdAndUserName(sheet, user);
        columns.flush();
        for (String key : new TreeSet<>(request.hidden())) {
            columns.save(new UserHiddenColumn(sheet, user, key));
        }
        return view(sheet, user);
    }

    private ColumnsView view(String sheet, String user) {
        return new ColumnsView(columns.findBySheetIdAndUserNameOrderByColumnKey(sheet, user).stream()
                .map(UserHiddenColumn::getColumnKey).toList());
    }
}
