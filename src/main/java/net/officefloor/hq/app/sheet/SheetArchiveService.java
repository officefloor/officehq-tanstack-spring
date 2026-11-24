package net.officefloor.hq.app.sheet;

import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Archiving a sheet: a steward may; anyone else, or a sheet already archived, is refused (409). */
@Service
public class SheetArchiveService {

    private final SheetService sheets;
    private final RoleService roles;
    private final Audit audit;

    public SheetArchiveService(SheetService sheets, RoleService roles, Audit audit) {
        this.sheets = sheets;
        this.roles = roles;
        this.audit = audit;
    }

    @Transactional
    public Sheet archive(String id, String user) {
        Sheet sheet = sheets.lock(id, user);
        if (!roles.isSteward(id, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may archive the sheet");
        }
        if (sheet.isArchived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the sheet is already archived");
        }
        sheet.archive();
        audit.recordChange("SHEET_ARCHIVED sheet=" + id + " by=" + user);
        return sheet;
    }
}
