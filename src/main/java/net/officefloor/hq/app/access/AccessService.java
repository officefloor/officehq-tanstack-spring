package net.officefloor.hq.app.access;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's roles and settings: its clerk limit, which with the roles decides who may settle what, and its floor. */
@Service
public class AccessService {

    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;
    private final RollupService rollup;

    public AccessService(SheetRoleRepository roles, SheetService sheets, EntityManager entityManager,
            ApplicationEventPublisher events, RollupService rollup) {
        this.rollup = rollup;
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

    /** The sheet with its settings. */
    @Transactional(readOnly = true)
    public Sheet settings(String sheetId) {
        return sheets.get(sheetId);
    }

    /**
     * Save the settings the form sent: the clerk limit when {@code setLimit} (null clears it), then
     * the floor when not null, then the terms when not null, then the late percent when not null, then the policy date when {@code setPolicyDate} (null clears it), then the period-numbering-from date when {@code setPeriodNumberingFrom} (null clears it), then each grade's own terms in {@code gradeTerms} (null clears it), then the cap when {@code setCap} (null clears it). The floor, the late percent and the cap move dues, so their change is followed by the rollup lines.
     */
    @Transactional
    public Sheet saveSettings(String sheetId, boolean setLimit, BigDecimal limit, BigDecimal floor, Integer terms,
            BigDecimal latePct, boolean setPolicyDate, LocalDate policyDate, boolean setPeriodNumberingFrom, LocalDate periodNumberingFrom,
            java.util.Map<String, Integer> gradeTerms, boolean setCap, BigDecimal cap, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        if (setLimit) {
            sheet.setClerkLimit(limit);
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=clerk-limit", "value=" + (limit == null ? "" : limit.toPlainString())));
        }
        if (floor != null) {
            rollup.tracking(sheetId, user, () -> {
                sheet.setFloor(floor);
                entityManager.flush();
                events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                        "key=floor", "value=" + floor.toPlainString()));
                return sheet;
            });
        }
        if (terms != null) {
            // Terms apply to claims created from now on: a claim's due-by is fixed when it is created.
            sheet.setTerms(terms);
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=terms", "value=" + terms));
        }
        // A grade's own terms (null: the sheet's terms). A claim's due-by is fixed when it is
        // created, so no figure moves.
        gradeTerms.forEach((grade, days) -> {
            sheet.setGradeTerms(grade, days);
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=terms-" + grade, "value=" + (days == null ? "" : days.toString())));
        });
        if (latePct != null) {
            rollup.tracking(sheetId, user, () -> {
                sheet.setLatePct(latePct);
                entityManager.flush();
                events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                        "key=late-pct", "value=" + latePct.toPlainString()));
                return sheet;
            });
        }
        if (setPolicyDate) {
            // The policy date decides how live figures round (null: the sheet's today).
            rollup.tracking(sheetId, user, () -> {
                sheet.setPolicyDate(policyDate);
                entityManager.flush();
                events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                        "key=policy-date", "value=" + (policyDate == null ? "" : policyDate.toString())));
                return sheet;
            });
        }
        if (setPeriodNumberingFrom) {
            // Decides only how claims opened from now on are numbered: no figure moves.
            sheet.setPeriodNumberingFrom(periodNumberingFrom);
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=period-numbering-from", "value=" + (periodNumberingFrom == null ? "" : periodNumberingFrom.toString())));
        }
        if (setCap) {
            // A person's due-total is held to the cap: their capped figure moves the rollup.
            rollup.tracking(sheetId, user, () -> {
                sheet.setCap(cap);
                entityManager.flush();
                events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                        "key=cap", "value=" + (cap == null ? "" : cap.toPlainString())));
                return sheet;
            });
        }
        return sheet;
    }

    /**
     * Whether the user may settle outright a claim of this due: a due of n/a (null) is within any
     * limit, and a steward settles anything; a clerk's settle of a claim above the sheet's clerk
     * limit instead sends it for a steward's approval. Runs in the caller's transaction.
     */
    @Transactional(readOnly = true)
    public boolean maySettle(String sheetId, String user, BigDecimal due) {
        BigDecimal limit = clerkLimit(sheetId);
        if (due == null || limit == null || due.compareTo(limit) <= 0) {
            return true;
        }
        return roleOf(sheetId, user) == Role.steward;
    }

    /** Whether the user is a steward on the sheet. */
    @Transactional(readOnly = true)
    public boolean isSteward(String sheetId, String user) {
        return roleOf(sheetId, user) == Role.steward;
    }

    /** Refuse, unless the user is a steward on the sheet (who approves or rejects a PENDING claim). */
    @Transactional(readOnly = true)
    public void requireSteward(String sheetId, String user) {
        if (roleOf(sheetId, user) != Role.steward) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can approve or reject a claim");
        }
    }
}
