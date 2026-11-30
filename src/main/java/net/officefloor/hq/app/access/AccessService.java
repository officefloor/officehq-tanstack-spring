package net.officefloor.hq.app.access;

import java.math.BigDecimal;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Who may do what on a sheet: each user name's role and the clerk limit. */
@Service
public class AccessService {

    private final RoleRepository roles;
    private final SheetRepository sheets;
    private final Audit audit;

    public AccessService(RoleRepository roles, SheetRepository sheets, Audit audit) {
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
    }

    private Sheet sheet(String sheetId) {
        return sheets.findById(sheetId).orElseThrow(() -> new SheetNotFoundException(sheetId));
    }

    /** The sheet's role assignments, by user name. */
    @Transactional(readOnly = true)
    public List<RoleAssignment> roles(String sheetId) {
        sheet(sheetId);
        return roles.findBySheetIdOrderByUserAsc(sheetId);
    }

    /** The user's role on the sheet: clerk unless assigned another. */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String user) {
        return roles.findBySheetIdAndUser(sheetId, user.trim()).map(RoleAssignment::getRole).orElse(Role.clerk);
    }

    /** Assign a role to a user name on the sheet. */
    @Transactional
    public RoleAssignment setRole(String sheetId, String by, String user, String roleName) {
        sheet(sheetId);
        Role role = Role.parse(roleName.trim());
        if (role == null) {
            throw new InvalidRoleException(roleName);
        }
        String name = user.trim();
        RoleAssignment assignment = roles.findBySheetIdAndUser(sheetId, name)
                .orElseGet(() -> new RoleAssignment(sheetId, name, role));
        assignment.setRole(role);
        assignment = roles.saveAndFlush(assignment);
        audit.change("ROLE_SET", sheetId, by, "user=" + name, "role=" + role.name());
        return assignment;
    }

    /** The sheet's clerk limit; null for no limit. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return sheet(sheetId).getClerkLimit();
    }

    /** Change the sheet's clerk limit (null: no limit). */
    @Transactional
    public BigDecimal setClerkLimit(String sheetId, String by, BigDecimal limit) {
        Sheet sheet = sheet(sheetId);
        sheet.setClerkLimit(limit);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=clerk-limit",
                "value=" + (limit == null ? "" : limit.toPlainString()));
        return limit;
    }

    /** Refuses a settle by a clerk of a claim due above the clerk limit; a due of n/a (null) is within
     *  any limit, and a steward settles anything. */
    @Transactional(readOnly = true)
    public void requireMaySettle(String sheetId, String user, Long claimId, BigDecimal due) {
        BigDecimal limit = clerkLimit(sheetId);
        if (limit == null || due == null || due.compareTo(limit) <= 0) {
            return;
        }
        if (roleOf(sheetId, user) == Role.steward) {
            return;
        }
        throw new ClerkLimitException(claimId, user.trim(), due, limit);
    }
}
