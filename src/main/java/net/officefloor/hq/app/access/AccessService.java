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
import net.officefloor.hq.app.sheet.SheetSettings;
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
    private final SheetSettings settings;

    public AccessService(SheetRoleRepository roles, SheetService sheets, Audit audit, Rollup rollup,
            SheetSettings settings) {
        this.settings = settings;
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

    /** The sheet's clerk limit in force on its today, or null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return settings.clerkLimitOn(sheetId, sheets.today(sheetId));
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
     * Saves the settings given (already checked); a null one is left as it is. A figure setting is
     * recorded from its from-date (blank: the sheet's today), keeping the values recorded from other
     * dates; its audit line carries the from-date when one was given. The clerk limit blank is no
     * limit. A floor, late percent or cap change moves dues, so its rollup lines follow it.
     */
    @Transactional
    public void saveSettings(String sheetId, String by, SettingsRequest r) {
        // a date that is not a real date is refused (400) before anything is saved
        LocalDate policy = dateOrNull(r.policyDate());
        LocalDate numberingFrom = dateOrNull(r.periodNumberingFrom());
        LocalDate limitFrom = dateOrNull(r.clerkLimitFrom());
        LocalDate floorFrom = dateOrNull(r.floorFrom());
        LocalDate termsFrom = dateOrNull(r.termsFrom());
        LocalDate latePctFrom = dateOrNull(r.latePctFrom());
        LocalDate termsAFrom = dateOrNull(r.termsAFrom());
        LocalDate termsBFrom = dateOrNull(r.termsBFrom());
        LocalDate termsCFrom = dateOrNull(r.termsCFrom());
        LocalDate capFrom = dateOrNull(r.capFrom());
        LocalDate proofThresholdFrom = dateOrNull(r.proofThresholdFrom());
        Sheet sheet = sheets.lock(sheetId);
        if (r.clerkLimit() != null) {
            String text = r.clerkLimit().strip();
            BigDecimal value = text.isEmpty() ? null : new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
            record(sheet, by, SheetSettings.CLERK_LIMIT, limitFrom, value == null ? null : value.toPlainString());
        }
        if (r.floor() != null) {
            BigDecimal value = new BigDecimal(r.floor().strip()).setScale(2, RoundingMode.UNNECESSARY);
            Rollup.Snapshot before = rollup.snapshot(sheetId);
            record(sheet, by, SheetSettings.FLOOR, floorFrom, value.toPlainString());
            rollup.recordChanges(sheetId, by, before);
        }
        if (r.terms() != null) {
            int value = Integer.parseInt(r.terms().strip());
            record(sheet, by, SheetSettings.TERMS, termsFrom, Integer.toString(value));
        }
        // a grade's own terms (blank: none, the grade uses the sheet's terms); claims already
        // made keep the due-by fixed when they were created
        saveGradeTerms(sheet, by, "A", r.termsA(), termsAFrom);
        saveGradeTerms(sheet, by, "B", r.termsB(), termsBFrom);
        saveGradeTerms(sheet, by, "C", r.termsC(), termsCFrom);
        if (r.latePct() != null) {
            BigDecimal value = new BigDecimal(r.latePct().strip()).setScale(2, RoundingMode.UNNECESSARY);
            Rollup.Snapshot before = rollup.snapshot(sheetId);
            record(sheet, by, SheetSettings.LATE_PCT, latePctFrom, value.toPlainString());
            rollup.recordChanges(sheetId, by, before);
        }
        if (r.policyDate() != null) {
            Rollup.Snapshot before = rollup.snapshot(sheetId);
            sheet.setPolicyDate(policy);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key=policy-date value="
                    + (policy == null ? "" : policy.toString()));
            rollup.recordChanges(sheetId, by, before);
        }
        if (r.periodNumberingFrom() != null) {
            sheet.setPeriodNumberingFrom(numberingFrom);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by
                    + " key=period-numbering-from value=" + (numberingFrom == null ? "" : numberingFrom.toString()));
        }
        if (r.cap() != null) {
            // a person's due-total is at most the cap (blank: none), so its rollup lines follow it
            String text = r.cap().strip();
            BigDecimal value = text.isEmpty() ? null : new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
            Rollup.Snapshot before = rollup.snapshot(sheetId);
            record(sheet, by, SheetSettings.CAP, capFrom, value == null ? null : value.toPlainString());
            rollup.recordChanges(sheetId, by, before);
        }
        if (r.proofThreshold() != null) {
            // a claim whose due is above it needs a proof to be settled or approved (blank: none)
            String text = r.proofThreshold().strip();
            BigDecimal value = text.isEmpty() ? null : new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
            record(sheet, by, SheetSettings.PROOF_THRESHOLD, proofThresholdFrom,
                    value == null ? null : value.toPlainString());
        }
    }

    private void saveGradeTerms(Sheet sheet, String by, String grade, String terms, LocalDate from) {
        if (terms == null) {
            return;
        }
        String text = terms.strip();
        Integer value = text.isEmpty() ? null : Integer.valueOf(text);
        record(sheet, by, SheetSettings.gradeTermsKey(grade), from, value == null ? null : value.toString());
    }

    /**
     * Records the setting's value (null: blank) from the from-date given, or the sheet's today when
     * none was, and its audit line: with from=&lt;date&gt; at its end when one was given.
     */
    private void record(Sheet sheet, String by, String key, LocalDate from, String value) {
        settings.record(sheet.getId(), key, from == null ? sheet.getToday() : from, value);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet.getId() + " by=" + by + " key=" + key
                + " value=" + (value == null ? "" : value) + (from == null ? "" : " from=" + from));
    }

    /**
     * The settings as the screen shows them: each figure setting's value in force on the sheet's
     * today (the floor, the late percent and the terms the starting value when none is recorded on
     * or before it; the others none).
     */
    @Transactional(readOnly = true)
    public SettingsView settingsView(String sheetId) {
        Sheet sheet = sheets.load(sheetId);
        LocalDate today = sheet.getToday();
        BigDecimal limit = settings.clerkLimitOn(sheetId, today);
        BigDecimal cap = settings.capOn(sheetId, today);
        BigDecimal proofThreshold = settings.proofThresholdOn(sheetId, today);
        return new SettingsView(limit == null ? null : limit.toPlainString(),
                settings.floorOn(sheetId, today).toPlainString(), settings.termsOn(sheetId, today),
                settings.latePctOn(sheetId, today).toPlainString(),
                sheet.getPolicyDate() == null ? null : sheet.getPolicyDate().toString(),
                sheet.getPeriodNumberingFrom() == null ? null : sheet.getPeriodNumberingFrom().toString(),
                settings.gradeTermsOn(sheetId, "A", today), settings.gradeTermsOn(sheetId, "B", today),
                settings.gradeTermsOn(sheetId, "C", today), cap == null ? null : cap.toPlainString(),
                proofThreshold == null ? null : proofThreshold.toPlainString(),
                settings.recorded(sheetId).stream()
                        .map(r -> new SettingsView.Recorded(r.getKey(), r.getFrom().toString(), r.getValue()))
                        .toList());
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
