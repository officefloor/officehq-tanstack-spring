package net.officefloor.hq.app.role;

import java.util.Arrays;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RoleService {

    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final Audit audit;

    public RoleService(SheetRoleRepository roles, SheetService sheets, Audit audit) {
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The roles set on a sheet, by user name. */
    @Transactional(readOnly = true)
    public List<SheetRole> list(String sheetId) {
        return roles.findBySheetIdOrderByUserNameAsc(sheetId);
    }

    /** A user's role on a sheet: clerk unless they were given another. */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String user) {
        return roles.findBySheetIdAndUserName(sheetId, user).map(SheetRole::getRole).orElse(Role.CLERK);
    }

    /** Whether a user is a viewer of a sheet: they see everything and can change nothing. */
    @Transactional(readOnly = true)
    public boolean isViewer(String sheetId, String user) {
        return roleOf(sheetId, user) == Role.VIEWER;
    }

    /**
     * Whether a user may take an action of the permission matrix (open, settle, void, reassign, close,
     * reopen): their role is among those the sheet's matrix gives it, or, with none given, the standing
     * rule — open, settle, void and close by clerk and steward; reassign and reopen by steward.
     */
    @Transactional(readOnly = true)
    public boolean may(String sheetId, String user, String action) {
        Role role = roleOf(sheetId, user);
        if (role == Role.VIEWER) {
            return false;
        }
        String given = sheets.settings(sheetId).permRoles(action);
        if (given == null) {
            return switch (action) {
                case "reassign", "reopen" -> role == Role.STEWARD;
                default -> true;
            };
        }
        return Arrays.stream(given.split(",")).map(String::trim).anyMatch(r -> r.equals(role.code()));
    }

    /** Refuse (with this status) an action the user's role is not allowed by the permission matrix. */
    @Transactional(readOnly = true)
    public void require(String sheetId, String user, String action, HttpStatus status, String reason) {
        if (!may(sheetId, user, action)) {
            throw new ResponseStatusException(status, reason);
        }
    }

    /** Give a user a role on a sheet, replacing any they had. */
    @Transactional
    public SheetRole set(String sheetId, String user, Role role, String by) {
        sheets.load(sheetId);
        SheetRole row = roles.findBySheetIdAndUserName(sheetId, user).orElse(null);
        if (row == null) {
            row = new SheetRole(sheetId, user, role);
        } else {
            row.setRole(role);
        }
        SheetRole saved = roles.saveAndFlush(row);
        audit.change("ROLE_SET", sheetId, by, "user", user, "role", role.code());
        return saved;
    }
}
