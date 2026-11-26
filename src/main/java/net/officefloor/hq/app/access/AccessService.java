package net.officefloor.hq.app.access;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's roles and its clerk limit, which together decide who may settle what. */
@Service
public class AccessService {

    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public AccessService(SheetRoleRepository roles, SheetService sheets, EntityManager entityManager,
            ApplicationEventPublisher events) {
        this.roles = roles;
        this.sheets = sheets;
        this.entityManager = entityManager;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<SheetRole> roles(String sheetId) {
        sheets.get(sheetId);
        return roles.findBySheetIdOrderByUserNameAsc(sheetId);
    }

    /** The user's role on the sheet: clerk unless given another. */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String user) {
        return roles.findById(new SheetRole.Key(sheetId, user.strip())).map(SheetRole::getRole).orElse(Role.clerk);
    }

    /** Give a user name a role on the sheet; refused for an unknown role. */
    @Transactional
    public SheetRole setRole(String sheetId, String name, String roleName, String user) {
        Role role = Role.parse(roleName == null ? null : roleName.strip());
        if (role == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such role");
        }
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        String who = name.strip();
        SheetRole r = roles.findById(new SheetRole.Key(sheetId, who)).orElseGet(() -> new SheetRole(sheetId, who, role));
        r.setRole(role);
        SheetRole saved = roles.saveAndFlush(r);
        events.publishEvent(new AuditEvent("ROLE_SET", sheetId, user.strip(),
                "user=" + saved.getUserName(), "role=" + saved.getRole().name()));
        return saved;
    }

    /** The sheet's clerk limit, or null for none. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return sheets.get(sheetId).getClerkLimit();
    }

    /** Set (or, with null, clear) the sheet's clerk limit. */
    @Transactional
    public Sheet setClerkLimit(String sheetId, BigDecimal limit, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        sheet.setClerkLimit(limit);
        events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                "key=clerk-limit", "value=" + (limit == null ? "" : limit.toPlainString())));
        return sheet;
    }

    /**
     * Refuse a settle by a clerk of a claim whose due is above the sheet's clerk limit. A due of n/a
     * (null) is within any limit; a steward settles anything. Runs in the caller's transaction.
     */
    @Transactional(readOnly = true)
    public void requireMaySettle(String sheetId, String user, BigDecimal due) {
        BigDecimal limit = clerkLimit(sheetId);
        if (due == null || limit == null || due.compareTo(limit) <= 0) {
            return;
        }
        if (roleOf(sheetId, user) != Role.steward) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "A clerk cannot settle a claim whose due is above the clerk limit " + limit.toPlainString());
        }
    }
}
