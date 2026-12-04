package net.officefloor.hq.app.settings;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A sheet's settings: the role each user name holds, and the clerk limit. */
@Service
public class SettingsService {

    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final Audit audit;

    public SettingsService(SheetRoleRepository roles, SheetService sheets, Audit audit) {
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The roles set on the sheet, by user name. */
    @Transactional
    public List<SheetRole> roles(String sheetId, String user) {
        sheets.load(sheetId, user);
        return roles.findBySheetIdOrderByUserNameAsc(sheetId);
    }

    /** Assign a role to a user name. */
    @Transactional
    public SheetRole setRole(String sheetId, String user, String name, Role role) {
        sheets.load(sheetId, user);
        SheetRole held = roles.findBySheetIdAndUserName(sheetId, name).orElse(null);
        if (held == null) {
            held = new SheetRole(sheetId, name, role);
        } else {
            held.setRole(role);
        }
        SheetRole saved = roles.saveAndFlush(held);
        audit.change("ROLE_SET", sheetId, user, "user=" + name, "role=" + role.value());
        return saved;
    }

    /** The role a user name holds on the sheet: clerk unless set otherwise. */
    @Transactional
    public Role roleOf(String sheetId, String name) {
        return roles.findBySheetIdAndUserName(sheetId, name).map(SheetRole::getRole).orElse(Role.CLERK);
    }

    /** The sheet's clerk limit; null for no limit. */
    @Transactional
    public BigDecimal clerkLimit(String sheetId, String user) {
        return sheets.load(sheetId, user).getClerkLimit();
    }

    /** Change the sheet's clerk limit (null: no limit). */
    @Transactional
    public Sheet setClerkLimit(String sheetId, String user, BigDecimal limit) {
        BigDecimal value = limit == null ? null : limit.setScale(2, RoundingMode.UNNECESSARY);
        Sheet saved = sheets.setClerkLimit(sheetId, user, value);
        audit.change("SETTING_CHANGED", sheetId, user, "key=clerk-limit",
                "value=" + (value == null ? "" : value.toPlainString()));
        return saved;
    }
}
