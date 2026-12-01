package net.officefloor.hq.app.access;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claims.Rollup;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Who may do what on a sheet: each user name's role (clerk unless set otherwise) and the sheet's
 * settings (the clerk limit, the highest due a clerk may settle, none: no limit; the floor; the
 * terms, the sheet's and each grade's; ...).
 */
@Service
public class AccessService {

    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final Audit audit;
    private final Rollup rollup;

    public AccessService(SheetRoleRepository roles, SheetService sheets, Audit audit, Rollup rollup) {
        this.rollup = rollup;
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<SheetRole> roles(String sheetId) {
        return roles.findBySheetIdOrderByUserAsc(sheetId);
    }

    /** The user's role on the sheet: clerk unless set otherwise. */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String user) {
        return roles.findBySheetIdAndUser(sheetId, user).map(SheetRole::getRole).orElse(Role.CLERK);
    }

    /** Give the user a role; a role other than clerk or steward is refused (400). */
    @Transactional
    public SheetRole setRole(String sheetId, String by, String user, String roleLabel) {
        Role role = Role.of(roleLabel);
        if (role == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such role: " + roleLabel);
        }
        String name = user.strip();
        // locked, so two users setting the same name's role at once never make two rows
        sheets.lock(sheetId);
        SheetRole row = roles.findBySheetIdAndUser(sheetId, name).orElseGet(() -> new SheetRole(sheetId, name, role));
        row.setRole(role);
        SheetRole saved = roles.saveAndFlush(row);
        audit.recordOnCommit("ROLE_SET sheet=" + sheetId + " by=" + by + " user=" + name + " role=" + role.label());
        return saved;
    }

    /** The sheet's clerk limit, or null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return sheets.load(sheetId).getClerkLimit();
    }

    /** The sheet's floor: no claim's live due is below it. */
    @Transactional(readOnly = true)
    public BigDecimal floor(String sheetId) {
        return sheets.load(sheetId).getFloor();
    }

    /** The sheet's terms: a claim's due-by is its date plus this many days. */
    @Transactional(readOnly = true)
    public int terms(String sheetId) {
        return sheets.load(sheetId).getTerms();
    }

    /** The sheet's late percent: an overdue claim gains it of its figure per full 30 days overdue. */
    @Transactional(readOnly = true)
    public BigDecimal latePct(String sheetId) {
        return sheets.load(sheetId).getLatePct();
    }

    /** The sheet's rounding policy date, or null when blank (then the sheet's today). */
    @Transactional(readOnly = true)
    public LocalDate policyDate(String sheetId) {
        return sheets.load(sheetId).getPolicyDate();
    }

    /** The sheet's period numbering from-date, or null when blank (off). */
    @Transactional(readOnly = true)
    public LocalDate periodNumberingFrom(String sheetId) {
        return sheets.load(sheetId).getPeriodNumberingFrom();
    }

    /**
     * Saves the settings given (already checked); a null one is left as it is. The clerk limit
     * blank is no limit. A floor or late percent change moves dues, so its rollup lines follow it.
     */
    @Transactional
    public void saveSettings(String sheetId, String by, String limit, String floor, String terms,
            String latePct, String policyDate, String periodNumberingFrom, String termsA, String termsB,
            String termsC, String cap) {
        // a date that is not a real date is refused (400) before anything is saved
        LocalDate policy = dateOrNull(policyDate);
        LocalDate numberingFrom = dateOrNull(periodNumberingFrom);
        Sheet sheet = sheets.lock(sheetId);
        if (limit != null) {
            String text = limit.strip();
            BigDecimal value = text.isEmpty() ? null : new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
            sheet.setClerkLimit(value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key=clerk-limit value="
                    + (value == null ? "" : value.toPlainString()));
        }
        if (floor != null) {
            BigDecimal value = new BigDecimal(floor.strip()).setScale(2, RoundingMode.UNNECESSARY);
            Rollup.Snapshot before = rollup.snapshot(sheetId);
            sheet.setFloor(value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key=floor value="
                    + value.toPlainString());
            rollup.recordChanges(sheetId, by, before);
        }
        if (terms != null) {
            int value = Integer.parseInt(terms.strip());
            sheet.setTerms(value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key=terms value=" + value);
        }
        // a grade's own terms (blank: none, the grade uses the sheet's terms); claims already
        // made keep the due-by fixed when they were created
        saveGradeTerms(sheet, by, "A", termsA);
        saveGradeTerms(sheet, by, "B", termsB);
        saveGradeTerms(sheet, by, "C", termsC);
        if (latePct != null) {
            BigDecimal value = new BigDecimal(latePct.strip()).setScale(2, RoundingMode.UNNECESSARY);
            Rollup.Snapshot before = rollup.snapshot(sheetId);
            sheet.setLatePct(value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key=late-pct value="
                    + value.toPlainString());
            rollup.recordChanges(sheetId, by, before);
        }
        if (policyDate != null) {
            Rollup.Snapshot before = rollup.snapshot(sheetId);
            sheet.setPolicyDate(policy);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key=policy-date value="
                    + (policy == null ? "" : policy.toString()));
            rollup.recordChanges(sheetId, by, before);
        }
        if (periodNumberingFrom != null) {
            sheet.setPeriodNumberingFrom(numberingFrom);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by
                    + " key=period-numbering-from value=" + (numberingFrom == null ? "" : numberingFrom.toString()));
        }
        if (cap != null) {
            // a person's due-total is at most the cap (blank: none), so its rollup lines follow it
            String text = cap.strip();
            BigDecimal value = text.isEmpty() ? null : new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
            Rollup.Snapshot before = rollup.snapshot(sheetId);
            sheet.setCap(value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key=cap value="
                    + (value == null ? "" : value.toPlainString()));
            rollup.recordChanges(sheetId, by, before);
        }
    }

    private void saveGradeTerms(Sheet sheet, String by, String grade, String terms) {
        if (terms == null) {
            return;
        }
        String text = terms.strip();
        Integer value = text.isEmpty() ? null : Integer.valueOf(text);
        sheet.setGradeTerms(grade, value);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet.getId() + " by=" + by + " key=terms-" + grade
                + " value=" + (value == null ? "" : value.toString()));
    }

    /** The sheet, made if it was never used. */
    @Transactional(readOnly = true)
    public Sheet sheet(String sheetId) {
        return sheets.load(sheetId);
    }

    /** The date given, null when absent or blank; one that is not a real yyyy-MM-dd date is refused (400). */
    private static LocalDate dateOrNull(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(text.strip());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + text.strip());
        }
    }

    /**
     * Refuses (422) a clerk settling a claim whose due is above the sheet's clerk limit. A steward
     * settles anything; a due of n/a (null) is within any limit.
     */
    public void refuseIfOverLimit(String sheetId, String user, BigDecimal due) {
        if (isOverLimit(sheetId, user, due)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "a clerk may settle a claim only when its due is at or below "
                            + clerkLimit(sheetId).toPlainString());
        }
    }

    /**
     * Whether the user is a clerk settling a claim whose due is above the sheet's clerk limit. A
     * steward settles anything; a due of n/a (null) is within any limit.
     */
    public boolean isOverLimit(String sheetId, String user, BigDecimal due) {
        if (due == null || roleOf(sheetId, user) == Role.STEWARD) {
            return false;
        }
        BigDecimal limit = clerkLimit(sheetId);
        return limit != null && due.compareTo(limit) > 0;
    }

    /** Refuses (403) a user who is not a steward of the sheet. */
    public void refuseUnlessSteward(String sheetId, String user, String what) {
        if (roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward may " + what);
        }
    }
}
