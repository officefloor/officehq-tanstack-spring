package net.officefloor.hq.app.role;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's settings on who may do what: the role each user name has, and the clerk limit. */
@Service
public class RoleService {

    private final SheetRoleRepository roles;
    private final SheetRepository sheetRepository;
    private final SheetService sheets;
    private final Audit audit;

    public RoleService(SheetRoleRepository roles, SheetRepository sheetRepository, SheetService sheets, Audit audit) {
        this.roles = roles;
        this.sheetRepository = sheetRepository;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The roles given on the sheet, by user name. */
    @Transactional(readOnly = true)
    public List<SheetRole> list(String sheetId) {
        return roles.findBySheetIdOrderByUserNameAsc(sheetId);
    }

    /** The role a user has on the sheet: clerk unless given another. */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String userName) {
        return roles.findBySheetIdAndUserName(sheetId, userName).map(SheetRole::getRole).orElse(Role.CLERK);
    }

    /** The sheet's clerk limit, or null for no limit. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getClerkLimit).orElse(null);
    }

    /** Give a user name a role on the sheet; a role that is not one is refused. */
    @Transactional
    public SheetRole setRole(String sheetId, String user, String userName, String roleCode) {
        Role role = Role.parse(roleCode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such role"));
        sheets.lock(sheetId, user);
        SheetRole saved = roles.findBySheetIdAndUserName(sheetId, userName)
                .map(r -> {
                    r.setRole(role);
                    return r;
                })
                .orElseGet(() -> new SheetRole(sheetId, userName, role));
        saved = roles.saveAndFlush(saved);
        audit.recordOnCommit("ROLE_SET sheet=" + sheetId + " by=" + user + " user=" + userName + " role=" + role.code());
        return saved;
    }

    /** Set the sheet's clerk limit (two decimals); null clears it. */
    @Transactional
    public Sheet setClerkLimit(String sheetId, String user, BigDecimal limit) {
        Sheet sheet = sheets.lock(sheetId, user);
        BigDecimal value = limit == null ? null : limit.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setClerkLimit(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=clerk-limit value="
                + (value == null ? "" : value.toPlainString()));
        return saved;
    }
}
