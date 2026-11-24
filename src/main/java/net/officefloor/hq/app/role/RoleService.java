package net.officefloor.hq.app.role;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's roles (clerk, the default, or steward, per user name) and its clerk limit. */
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

    @Transactional
    public List<SheetRole> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return roles.findBySheetIdOrderByUserNameAsc(sheetId);
    }

    /** Gives the named user a role on the sheet, replacing the one they had. */
    @Transactional
    public SheetRole setRole(String sheetId, String user, String name, String role) {
        sheets.lock(sheetId, user);
        SheetRole r = roles.findBySheetIdAndUserName(sheetId, name)
                .orElseGet(() -> new SheetRole(sheetId, name, role));
        r.setRole(role);
        SheetRole saved;
        try {
            saved = roles.saveAndFlush(r);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "role set meanwhile; try again");
        }
        audit.recordChange("ROLE_SET sheet=" + sheetId + " by=" + user + " user=" + name + " role=" + role);
        return saved;
    }

    /** The role the named user has on the sheet: clerk unless set otherwise. */
    @Transactional
    public String roleOf(String sheetId, String name) {
        return roles.findBySheetIdAndUserName(sheetId, name).map(SheetRole::getRole).orElse(SheetRole.CLERK);
    }

    /** Sets the sheet's clerk limit (null: no limit). */
    @Transactional
    public Sheet setClerkLimit(String sheetId, String user, BigDecimal limit) {
        Sheet sheet = sheets.lock(sheetId, user);
        BigDecimal scaled = limit == null ? null : limit.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setClerkLimit(scaled);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=clerk-limit value="
                + (scaled == null ? "" : scaled.toPlainString()));
        return sheet;
    }

    /** Refuses (409) a clerk settling a claim whose due is above the sheet's clerk limit. A due of
     *  n/a (null) is within any limit; a steward settles anything. */
    @Transactional
    public void requireMaySettle(Sheet sheet, String user, BigDecimal due) {
        BigDecimal limit = sheet.getClerkLimit();
        if (limit == null || due == null || due.compareTo(limit) <= 0) {
            return;
        }
        if (SheetRole.STEWARD.equals(roleOf(sheet.getId(), user))) {
            return;
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "a clerk cannot settle a claim with due above the clerk limit " + limit.toPlainString());
    }
}
