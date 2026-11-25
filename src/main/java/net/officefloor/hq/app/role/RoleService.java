package net.officefloor.hq.app.role;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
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
    private final RollupService rollup;
    private final DelegationRepository delegationStore;
    private final Delegations delegations;
    private final net.officefloor.hq.app.rate.RateChain rateChain;
    private final net.officefloor.hq.app.grade.GradeService grades;

    public RoleService(SheetRoleRepository roles, SheetService sheets, Audit audit, RollupService rollup,
            DelegationRepository delegationStore, Delegations delegations,
            net.officefloor.hq.app.rate.RateChain rateChain, net.officefloor.hq.app.grade.GradeService grades) {
        this.grades = grades;
        this.rateChain = rateChain;
        this.rollup = rollup;
        this.delegationStore = delegationStore;
        this.delegations = delegations;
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

    /** The role the named user acts in on the sheet: steward while a delegation of the steward role
     *  to them covers the sheet's today, else the role set for them (clerk unless set otherwise). */
    @Transactional
    public String roleOf(String sheetId, String name) {
        if (delegations.delegatorOf(sheetId, name).isPresent()) {
            return SheetRole.STEWARD;
        }
        return setRoleOf(sheetId, name);
    }

    /** The role set for the named user on the sheet, delegations aside: clerk unless set otherwise. */
    @Transactional
    public String setRoleOf(String sheetId, String name) {
        return roles.findBySheetIdAndUserName(sheetId, name).map(SheetRole::getRole).orElse(SheetRole.CLERK);
    }

    /** The sheet's delegations of the steward role, in the order they were made. */
    @Transactional
    public List<Delegation> delegations(String sheetId, String user) {
        sheets.load(sheetId, user);
        return delegations.list(sheetId);
    }

    /** A steward (by the role set for them, not one delegated) delegates the steward role to the
     *  named user from the from-date (null: the sheet's today) to the to-date, both inclusive.
     *  Anyone else, or a to-date before the from-date, is refused (409). */
    @Transactional
    public Delegation delegate(String sheetId, String user, String name, LocalDate from, LocalDate to) {
        Sheet sheet = sheets.lock(sheetId, user);
        if (!SheetRole.STEWARD.equals(setRoleOf(sheetId, user))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may delegate the steward role");
        }
        LocalDate start = from != null ? from : sheet.getToday();
        if (to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the to-date is before the from-date");
        }
        Delegation saved = delegationStore.saveAndFlush(new Delegation(sheetId, user, name, start, to));
        audit.recordChange("DELEGATED sheet=" + sheetId + " by=" + user + " user=" + name
                + " from=" + start + " to=" + to);
        return saved;
    }

    /** Records a dated setting's value (null: none) from the from-date (null: the sheet's today),
     *  keeping the values recorded for other dates and replacing the one recorded for that date. A
     *  change of a floor, late percent or cap can move live figures, so it is followed by how it
     *  moved the rollup. The audit line names the from-date only when one was given. */
    private Sheet record(String sheetId, String user, String key, String value, LocalDate from) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        sheet.record(key, from != null ? from : sheet.getToday(), value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + key + " value="
                + (value == null ? "" : value) + (from != null ? " from=" + from : ""));
        rollup.recordMoves(sheetId, user, before);
        return sheet;
    }

    private static String amount(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    /** Sets the sheet's clerk limit (null: no limit) from a date: the limit in force on the sheet's
     *  today is the highest due a clerk may settle. */
    @Transactional
    public Sheet setClerkLimit(String sheetId, String user, BigDecimal limit, LocalDate from) {
        return record(sheetId, user, Sheet.CLERK_LIMIT, amount(limit), from);
    }

    /** Sets a grade's own clerk limit (null: none, the sheet's applies) from a date. */
    @Transactional
    public Sheet setGradeClerkLimit(String sheetId, String user, String grade, BigDecimal limit, LocalDate from) {
        grades.requireGrade(sheetId, grade);
        return record(sheetId, user, Sheet.gradeClerkLimitKey(grade), amount(limit), from);
    }

    /** Sets the sheet's floor from a date: a claim's live due is at least the floor in force on its date. */
    @Transactional
    public Sheet setFloor(String sheetId, String user, BigDecimal floor, LocalDate from) {
        return record(sheetId, user, Sheet.FLOOR, amount(floor), from);
    }

    /** Sets the sheet's cap (null: no cap) from a date: a person's due-total is at most the cap in
     *  force on the sheet's today. */
    @Transactional
    public Sheet setCap(String sheetId, String user, BigDecimal cap, LocalDate from) {
        return record(sheetId, user, Sheet.CAP, amount(cap), from);
    }

    /** Sets the sheet's proof threshold (null: none) from a date: a claim whose due is above the one
     *  in force on its date needs a proof before it is settled or approved. */
    @Transactional
    public Sheet setProofThreshold(String sheetId, String user, BigDecimal threshold, LocalDate from) {
        return record(sheetId, user, Sheet.PROOF_THRESHOLD, amount(threshold), from);
    }

    /** Sets a grade's own proof threshold (null: none, the sheet's applies) from a date: a claim whose
     *  person's grade on the claim's date has one in force then needs a proof above it instead. */
    @Transactional
    public Sheet setGradeProofThreshold(String sheetId, String user, String grade, BigDecimal threshold, LocalDate from) {
        grades.requireGrade(sheetId, grade);
        return record(sheetId, user, Sheet.gradeProofThresholdKey(grade), amount(threshold), from);
    }

    /** Sets the sheet's note threshold (null: none) from a date: a claim whose due is above the one
     *  in force on its date cannot be opened with an empty note. */
    @Transactional
    public Sheet setNoteThreshold(String sheetId, String user, BigDecimal threshold, LocalDate from) {
        return record(sheetId, user, Sheet.NOTE_THRESHOLD, amount(threshold), from);
    }

    /** Sets the sheet's review threshold (null: none) from a date: a claim whose due is above the one
     *  in force on its date goes to REVIEW when opened, until a steward reviews it. */
    @Transactional
    public Sheet setReviewThreshold(String sheetId, String user, BigDecimal threshold, LocalDate from) {
        return record(sheetId, user, Sheet.REVIEW_THRESHOLD, amount(threshold), from);
    }

    /** Sets the sheet's terms in days from a date: a claim then created for a person whose grade has
     *  no terms of its own on the claim's date is due by its date plus the terms in force on it. A
     *  claim's due-by is fixed when it is created, so this moves no due. */
    @Transactional
    public Sheet setTerms(String sheetId, String user, int terms, LocalDate from) {
        return record(sheetId, user, Sheet.TERMS, Integer.toString(terms), from);
    }

    /** Sets a grade's own terms in days from a date: a claim then created for a person of that grade
     *  (on the claim's date) is due by its date plus the grade's terms in force on it. */
    @Transactional
    public Sheet setGradeTerms(String sheetId, String user, String grade, int terms, LocalDate from) {
        grades.requireGrade(sheetId, grade);
        return record(sheetId, user, Sheet.gradeTermsKey(grade), Integer.toString(terms), from);
    }

    /** Sets a grade's grace days (null: none) from a date: a claim whose person's grade in force on
     *  the claim's date has grace days in force on that date is overdue, and its late charge counted,
     *  from its due-by plus them. Moves live figures, so it is followed by how it moved the rollup. */
    @Transactional
    public Sheet setGradeGrace(String sheetId, String user, String grade, Integer days, LocalDate from) {
        grades.requireGrade(sheetId, grade);
        return record(sheetId, user, Sheet.gradeGraceKey(grade), days == null ? null : Integer.toString(days), from);
    }

    /** Sets the sheet's late percent from a date: an overdue claim's due gains, for every full 30 days
     *  overdue, the percent in force on that boundary date of its figure. */
    @Transactional
    public Sheet setLatePct(String sheetId, String user, BigDecimal pct, LocalDate from) {
        return record(sheetId, user, Sheet.LATE_PCT, amount(pct), from);
    }

    /** Sets the sheet's rounding mode (half-up or half-even; null: none) from a date: a claim whose
     *  rounding date has a mode in force rounds its live figures by it, else by the policy date.
     *  Anything else is refused (400). Moves live figures, so it is followed by how it moved the rollup. */
    @Transactional
    public Sheet setRounding(String sheetId, String user, String mode, LocalDate from) {
        String value = mode == null || mode.isBlank() ? null : mode.strip();
        if (value != null && !value.equals(Sheet.HALF_UP) && !value.equals(Sheet.HALF_EVEN)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a rounding mode is blank, half-up or half-even");
        }
        return record(sheetId, user, Sheet.ROUNDING, value, from);
    }

    /** Sets the sheet's rounding policy date (null: the sheet's today): a claim dated before it rounds
     *  half up, one on or after it half to even. Moves live figures, so it is followed by how it
     *  moved the rollup. */
    @Transactional
    public Sheet setPolicyDate(String sheetId, String user, java.time.LocalDate date) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        sheet.setPolicyDate(date);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=policy-date value="
                + (date == null ? "" : date.toString()));
        rollup.recordMoves(sheetId, user, before);
        return sheet;
    }

    /** Sets the sheet's period-numbering-from date (null: off). Numbers already given out stay. */
    @Transactional
    public Sheet setPeriodNumberingFrom(String sheetId, String user, java.time.LocalDate date) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setPeriodNumberingFrom(date);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=period-numbering-from value="
                + (date == null ? "" : date.toString()));
        return sheet;
    }

    /** Sets the sheet's entry date (null: off): while set, the default date of a new claim. */
    @Transactional
    public Sheet setEntryDate(String sheetId, String user, java.time.LocalDate date) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setEntryDate(date);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=entry-date value="
                + (date == null ? "" : date.toString()));
        return sheet;
    }

    /** Sets the sheet's grace days (null: off). Not dated: it replaces the value it had. Closes
     *  nothing by itself: periods close when the sheet's today next changes. */
    @Transactional
    public Sheet setGraceDays(String sheetId, String user, Integer days) {
        Sheet sheet = sheets.lock(sheetId, user);
        String value = days == null ? null : Integer.toString(days);
        sheet.forget(Sheet.GRACE_DAYS);
        sheet.record(Sheet.GRACE_DAYS, Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.GRACE_DAYS
                + " value=" + (value == null ? "" : value));
        return sheet;
    }

    /** Sets the sheet's escalation gap in days (null: off). Not dated: it replaces the value it had. */
    @Transactional
    public Sheet setEscalateAfter(String sheetId, String user, Integer days) {
        Sheet sheet = sheets.lock(sheetId, user);
        String value = days == null ? null : Integer.toString(days);
        sheet.forget(Sheet.ESCALATE_AFTER);
        sheet.record(Sheet.ESCALATE_AFTER, Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.ESCALATE_AFTER
                + " value=" + (value == null ? "" : value));
        return sheet;
    }

    /** Sets the sheet's maximum of open claims per person (null: none). Not dated: it replaces the value it had. */
    @Transactional
    public Sheet setMaxOpen(String sheetId, String user, Integer max) {
        Sheet sheet = sheets.lock(sheetId, user);
        String value = max == null ? null : Integer.toString(max);
        sheet.forget(Sheet.MAX_OPEN);
        sheet.record(Sheet.MAX_OPEN, Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.MAX_OPEN
                + " value=" + (value == null ? "" : value));
        return sheet;
    }

    /** Sets one of the sheet's score thresholds (null: blank). Not dated: it replaces the value it had. */
    @Transactional
    public Sheet setScoreThreshold(String sheetId, String user, String key, Integer threshold) {
        Sheet sheet = sheets.lock(sheetId, user);
        String value = threshold == null ? null : Integer.toString(threshold);
        sheet.forget(key);
        sheet.record(key, Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + key
                + " value=" + (value == null ? "" : value));
        return sheet;
    }

    /** Sets the sheet's score log switch: "on" or blank (off). Not dated: it replaces the value it had. */
    @Transactional
    public Sheet setScoreLog(String sheetId, String user, String on) {
        String value = on == null ? "" : on.strip();
        if (!value.isEmpty() && !value.equals("on")) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "the score log is on or blank");
        }
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.forget(Sheet.SCORE_LOG);
        sheet.record(Sheet.SCORE_LOG, Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.SCORE_LOG
                + " value=" + value);
        return sheet;
    }

    /** Sets the sheet's review SLA in days (null: none). Not dated: it replaces the value it had. */
    @Transactional
    public Sheet setReviewSla(String sheetId, String user, Integer days) {
        Sheet sheet = sheets.lock(sheetId, user);
        String value = days == null ? null : Integer.toString(days);
        sheet.forget(Sheet.REVIEW_SLA);
        sheet.record(Sheet.REVIEW_SLA, Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.REVIEW_SLA
                + " value=" + (value == null ? "" : value));
        return sheet;
    }

    /** Sets the sheet's pending SLA in days (null: none). Not dated: it replaces the value it had. */
    @Transactional
    public Sheet setPendingSla(String sheetId, String user, Integer days) {
        Sheet sheet = sheets.lock(sheetId, user);
        String value = days == null ? null : Integer.toString(days);
        sheet.forget(Sheet.PENDING_SLA);
        sheet.record(Sheet.PENDING_SLA, Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.PENDING_SLA
                + " value=" + (value == null ? "" : value));
        return sheet;
    }

    /** Sets the sheet's fiscal year start month, 1 to 12. Not dated: it replaces the value it had. */
    @Transactional
    public Sheet setFiscalStartMonth(String sheetId, String user, int month) {
        if (month < 1 || month > 12) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "a fiscal start month is 1 to 12");
        }
        Sheet sheet = sheets.lock(sheetId, user);
        String value = Integer.toString(month);
        sheet.forget(Sheet.FISCAL_START_MONTH);
        sheet.record(Sheet.FISCAL_START_MONTH, Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.FISCAL_START_MONTH
                + " value=" + value);
        return sheet;
    }

    /** Sets the sheet's pot (null: none). Not dated: it replaces the value it had. Each balanced
     *  pool splits it among its members by share. */
    @Transactional
    public Sheet setPot(String sheetId, String user, BigDecimal pot) {
        Sheet sheet = sheets.lock(sheetId, user);
        // The cuts count under the cap, so a change of the pot can move the rollup.
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        String value = amount(pot);
        sheet.forget(Sheet.POT);
        sheet.record(Sheet.POT, Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.POT
                + " value=" + (value == null ? "" : value));
        rollup.recordMoves(sheetId, user, before);
        return sheet;
    }

    /** Sets the sheet's alert threshold (null: off). Not dated: it replaces the value it had. */
    @Transactional
    public Sheet setAlertThreshold(String sheetId, String user, BigDecimal threshold) {
        Sheet sheet = sheets.lock(sheetId, user);
        String value = amount(threshold);
        sheet.forget(Sheet.ALERT_THRESHOLD);
        sheet.record(Sheet.ALERT_THRESHOLD, Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.ALERT_THRESHOLD
                + " value=" + (value == null ? "" : value));
        return sheet;
    }

    /** Sets the sheet's parent (null or blank: none). Not dated: it replaces the value it had.
     *  Refused (409) when it names the sheet itself, a sheet never loaded, or a sheet that has this
     *  sheet as an ancestor. Rates the sheet takes from its parents can move live figures, so it is
     *  followed by how it moved the rollup. */
    @Transactional
    public Sheet setParent(String sheetId, String user, String parent) {
        Sheet sheet = sheets.lock(sheetId, user);
        String value = parent == null ? "" : parent.strip();
        if (!value.isEmpty()) {
            if (value.equals(sheetId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "a sheet cannot be its own parent");
            }
            if (!sheets.exists(value)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "the parent sheet has never been loaded");
            }
            if (rateChain.ancestors(value, Integer.MAX_VALUE).contains(sheetId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "the parent sheet has this sheet as an ancestor");
            }
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        sheet.setParent(value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.PARENT
                + " value=" + value);
        rollup.recordMoves(sheetId, user, before);
        return sheet;
    }

    /** Sets the sheet's proof kinds (blank: none), a comma separated list of receipt and photo. Not
     *  dated: it replaces the value it had. */
    @Transactional
    public Sheet setProofKinds(String sheetId, String user, String kinds) {
        Sheet sheet = sheets.lock(sheetId, user);
        String value = kinds == null ? "" : String.join(",",
                java.util.Arrays.stream(kinds.split(",")).map(String::strip).filter(k -> !k.isEmpty()).toList());
        sheet.forget(Sheet.PROOF_KINDS);
        sheet.record(Sheet.PROOF_KINDS, Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.PROOF_KINDS
                + " value=" + value);
        return sheet;
    }

    /** Sets the sheet's default grade (blank: A), one of the grades. Not dated: it replaces the value
     *  it had. It changes no one: only people added after it take it. */
    @Transactional
    public Sheet setDefaultGrade(String sheetId, String user, String grade) {
        String value = grade == null ? "" : grade.strip();
        if (!value.isEmpty() && !grades.isGrade(sheetId, value)) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "a default grade is blank or one of the grades");
        }
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.forget(Sheet.DEFAULT_GRADE);
        sheet.record(Sheet.DEFAULT_GRADE, Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.DEFAULT_GRADE
                + " value=" + value);
        return sheet;
    }

    /** Sets an action's entry in the permission matrix (blank: the standing rule). Not dated: it
     *  applies from the beginning of time, replacing the entry it had. */
    @Transactional
    public Sheet setPermission(String sheetId, String user, String action, String roles) {
        Sheet sheet = sheets.lock(sheetId, user);
        String value = roles == null ? "" : roles.strip();
        sheet.forget(Sheet.permKey(action));
        sheet.record(Sheet.permKey(action), Sheet.UNDATED, value);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + Sheet.permKey(action)
                + " value=" + value);
        return sheet;
    }

    /** Refuses (409) the user whose role the sheet's permission matrix does not allow the action. */
    @Transactional
    public void requireAllowed(Sheet sheet, String user, String action) {
        if (!sheet.allows(action, roleOf(sheet.getId(), user))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "your role may not " + action + " here");
        }
    }

    /** Whether the user may settle a claim with this due outright: a due of n/a (null) is within any
     *  limit, and a steward settles anything; a clerk's settle above the clerk limit is left PENDING
     *  for a steward to approve instead. */
    @Transactional
    public boolean maySettle(Sheet sheet, String user, BigDecimal due, String grade, java.time.LocalDate claimDate) {
        // The clerk limit in force on the claim's own date.
        BigDecimal limit = sheet.clerkLimitFor(grade, claimDate);
        if (limit == null || due == null || due.compareTo(limit) <= 0) {
            return true;
        }
        return isSteward(sheet.getId(), user);
    }

    /** Whether the named user is a viewer of the sheet: one who may change nothing. */
    @Transactional(readOnly = true)
    public boolean isViewer(String sheetId, String user) {
        return SheetRole.VIEWER.equals(roleOf(sheetId, user));
    }

    /** Whether the sheet is archived: every change on it is refused. */
    @Transactional(readOnly = true)
    public boolean isArchived(String sheetId) {
        return sheets.isArchived(sheetId);
    }

    /** Whether the named user is a steward of the sheet. */
    @Transactional
    public boolean isSteward(String sheetId, String user) {
        return SheetRole.STEWARD.equals(roleOf(sheetId, user));
    }
}
