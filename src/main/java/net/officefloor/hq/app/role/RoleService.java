package net.officefloor.hq.app.role;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the roles on a sheet: lists them, sets a user's role, and tells the role of any name. */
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

    @Transactional(readOnly = true)
    public List<SheetRole> list(String sheetId) {
        sheets.get(sheetId);
        return roles.findBySheetIdOrderByUserAsc(sheetId);
    }

    @Transactional
    public SheetRole set(String sheetId, String by, String user, Role role) {
        sheets.get(sheetId);
        String name = user.strip();
        SheetRole held = roles.findBySheetIdAndUser(sheetId, name)
                .map(r -> {
                    r.setRole(role);
                    return r;
                })
                .orElseGet(() -> new SheetRole(sheetId, name, role));
        held = roles.saveAndFlush(held);
        audit.recordOnCommit("ROLE_SET sheet=" + sheetId + " by=" + by.strip()
                + " user=" + name + " role=" + role.code());
        return held;
    }

    /** The role a name holds on the sheet: clerk unless it has been given another. */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String user) {
        return roles.findBySheetIdAndUser(sheetId, user.strip()).map(SheetRole::getRole).orElse(Role.CLERK);
    }

    /**
     * Refuses (403) an action the sheet's permission matrix does not allow the user's role to take
     * (a blank entry: the standing rule).
     */
    @Transactional(readOnly = true)
    public void requireAllowed(String sheetId, String user, String action) {
        Role role = roleOf(sheetId, user);
        if (!sheets.get(sheetId).allows(action, role.code())) {
            throw new PermissionDeniedException("A " + role.code() + " may not " + action + " on sheet " + sheetId);
        }
    }

    /** Whether the name is a viewer on the sheet: one who may change nothing. */
    @Transactional(readOnly = true)
    public boolean isViewer(String sheetId, String user) {
        return user != null && roleOf(sheetId, user) == Role.VIEWER;
    }

    /** Refuses (403) any change by a viewer: a viewer sees every screen and may change nothing. */
    @Transactional(readOnly = true)
    public void requireEditor(String sheetId, String user) {
        if (isViewer(sheetId, user)) {
            throw new PermissionDeniedException("A viewer may not change sheet " + sheetId);
        }
    }
}
