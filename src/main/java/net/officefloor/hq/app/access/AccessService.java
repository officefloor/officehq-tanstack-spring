package net.officefloor.hq.app.access;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claims.Rollup;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetParents;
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

    /** The actions the permission matrix covers, in the order the screen shows them. */
    public static final List<String> ACTIONS = List.of("open", "settle", "void", "reassign", "close", "reopen", "today");

    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final Audit audit;
    private final Rollup rollup;
    private final SheetSettings settings;
    private final DelegationRepository delegations;
    private final SheetParents parents;

    public AccessService(SheetRoleRepository roles, SheetService sheets, Audit audit, Rollup rollup,
            SheetSettings settings, DelegationRepository delegations, SheetParents parents) {
        this.delegations = delegations;
        this.parents = parents;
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

    /**
     * The role the user acts in on the sheet: a steward while a steward's delegation to them covers
     * the sheet's today; otherwise their own role (clerk unless set otherwise).
     */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String user) {
        return roleOn(sheetId, user, sheets.today(sheetId));
    }

    /** As {@link #roleOf}, with the delegations in force on the given day. */
    @Transactional(readOnly = true)
    public Role roleOn(String sheetId, String user, LocalDate day) {
        Role own = ownRoleOf(sheetId, user);
        if (own != Role.STEWARD && delegatorOn(sheetId, user, day) != null) {
            return Role.STEWARD;
        }
        return own;
    }

    /** The user's own role on the sheet, delegations aside: clerk unless set otherwise. */
    @Transactional(readOnly = true)
    public Role ownRoleOf(String sheetId, String user) {
        return roles.findBySheetIdAndUser(sheetId, user).map(SheetRole::getRole).orElse(Role.CLERK);
    }

    /**
     * The steward whose delegation makes the user act as a steward on the sheet's today (the latest
     * made, when more than one covers it), or null when none does or the user is a steward of their own.
     */
    @Transactional(readOnly = true)
    public String delegatorOf(String sheetId, String user) {
        return delegatorOn(sheetId, user, sheets.today(sheetId));
    }

    /** As {@link #delegatorOf}, on the given day rather than the sheet's today. */
    @Transactional(readOnly = true)
    public String delegatorOn(String sheetId, String user, LocalDate day) {
        if (user == null) {
            return null;
        }
        List<Delegation> theirs = delegations.findBySheetIdAndUserOrderByIdDesc(sheetId, user);
        if (theirs.isEmpty() || ownRoleOf(sheetId, user) == Role.STEWARD) {
            return null;
        }
        return theirs.stream().filter(d -> d.covers(day)).map(Delegation::getDelegatedBy).findFirst().orElse(null);
    }

    @Transactional(readOnly = true)
    public List<Delegation> delegations(String sheetId) {
        return delegations.findBySheetIdOrderByIdAsc(sheetId);
    }

    /**
     * A steward (of their own, not by a delegation) delegates the steward role to the user from the
     * from-date (blank: the sheet's today) to the to-date (blank: the from-date), inclusive. Anyone
     * else is refused (403); a to-date before the from-date, or a date that is not a date, (400).
     */
    @Transactional
    public Delegation delegate(String sheetId, String by, DelegationRequest r) {
        LocalDate from = dateOrNull(r.from());
        LocalDate to = dateOrNull(r.to());
        String name = r.user().strip();
        sheets.lock(sheetId);
        if (ownRoleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward may delegate the steward role");
        }
        if (from == null) {
            from = sheets.today(sheetId);
        }
        if (to == null) {
            to = from;
        }
        if (to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the to-date is before the from-date");
        }
        Delegation saved = delegations.saveAndFlush(new Delegation(sheetId, name, by, from, to));
        audit.recordOnCommit("DELEGATED sheet=" + sheetId + " by=" + by + " user=" + name + " from=" + from
                + " to=" + to);
        return saved;
    }

    /** Give the user a role; a role other than clerk, steward, viewer or restricted is refused (400). */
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
        LocalDate entryDate = dateOrNull(r.entryDate());
        LocalDate limitFrom = dateOrNull(r.clerkLimitFrom());
        LocalDate floorFrom = dateOrNull(r.floorFrom());
        LocalDate termsFrom = dateOrNull(r.termsFrom());
        LocalDate latePctFrom = dateOrNull(r.latePctFrom());
        LocalDate termsAFrom = dateOrNull(r.termsAFrom());
        LocalDate termsBFrom = dateOrNull(r.termsBFrom());
        LocalDate termsCFrom = dateOrNull(r.termsCFrom());
        LocalDate capFrom = dateOrNull(r.capFrom());
        LocalDate proofThresholdFrom = dateOrNull(r.proofThresholdFrom());
        LocalDate noteThresholdFrom = dateOrNull(r.noteThresholdFrom());
        LocalDate graceAFrom = dateOrNull(r.graceAFrom());
        LocalDate graceBFrom = dateOrNull(r.graceBFrom());
        LocalDate graceCFrom = dateOrNull(r.graceCFrom());
        LocalDate proofThresholdAFrom = dateOrNull(r.proofThresholdAFrom());
        LocalDate proofThresholdBFrom = dateOrNull(r.proofThresholdBFrom());
        LocalDate proofThresholdCFrom = dateOrNull(r.proofThresholdCFrom());
        LocalDate roundingFrom = dateOrNull(r.roundingFrom());
        LocalDate clerkLimitAFrom = dateOrNull(r.clerkLimitAFrom());
        LocalDate clerkLimitBFrom = dateOrNull(r.clerkLimitBFrom());
        LocalDate clerkLimitCFrom = dateOrNull(r.clerkLimitCFrom());
        LocalDate reviewThresholdFrom = dateOrNull(r.reviewThresholdFrom());
        // a permission naming anything but clerk or steward is refused (400) before anything is saved
        Map<String, String> perms = new LinkedHashMap<>();
        putPerm(perms, "open", r.permOpen());
        putPerm(perms, "settle", r.permSettle());
        putPerm(perms, "void", r.permVoid());
        putPerm(perms, "reassign", r.permReassign());
        putPerm(perms, "close", r.permClose());
        putPerm(perms, "reopen", r.permReopen());
        putPerm(perms, "today", r.permToday());
        // a fiscal start month outside 1 to 12 is refused (400) before anything is saved
        Integer fiscalStart = null;
        if (r.fiscalStartMonth() != null) {
            fiscalStart = Integer.valueOf(r.fiscalStartMonth().strip());
            if (fiscalStart < 1 || fiscalStart > 12) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "fiscal start month not 1 to 12");
            }
        }
        Sheet sheet = sheets.lock(sheetId);
        // a parent that is this sheet, a sheet never loaded, or one with this sheet as an ancestor
        // is refused (400) before anything is saved
        String parent = r.parent() == null ? null : parents.check(sheetId, r.parent());
        if (r.clerkLimit() != null) {
            String text = r.clerkLimit().strip();
            BigDecimal value = text.isEmpty() ? null : new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
            record(sheet, by, SheetSettings.CLERK_LIMIT, limitFrom, value == null ? null : value.toPlainString());
        }
        // a grade's own clerk limit (blank: none, the sheet's applies to its claims)
        saveGradeMoney(sheet, by, SheetSettings.gradeClerkLimitKey("A"), r.clerkLimitA(), clerkLimitAFrom);
        saveGradeMoney(sheet, by, SheetSettings.gradeClerkLimitKey("B"), r.clerkLimitB(), clerkLimitBFrom);
        saveGradeMoney(sheet, by, SheetSettings.gradeClerkLimitKey("C"), r.clerkLimitC(), clerkLimitCFrom);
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
        if (r.rounding() != null) {
            // a claim dated when a rounding mode is in force rounds by it (blank: none), so dues move
            String text = r.rounding().strip();
            Rollup.Snapshot before = rollup.snapshot(sheetId);
            record(sheet, by, SheetSettings.ROUNDING, roundingFrom, text.isEmpty() ? null : text);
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
        if (r.entryDate() != null) {
            // not dated: while set, the default date of a new claim in place of the sheet's today
            sheet.setEntryDate(entryDate);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key=entry-date value="
                    + (entryDate == null ? "" : entryDate.toString()));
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
        // a grade's own proof threshold (blank: none, the sheet's applies to its claims)
        saveGradeProofThreshold(sheet, by, "A", r.proofThresholdA(), proofThresholdAFrom);
        saveGradeProofThreshold(sheet, by, "B", r.proofThresholdB(), proofThresholdBFrom);
        saveGradeProofThreshold(sheet, by, "C", r.proofThresholdC(), proofThresholdCFrom);
        if (r.noteThreshold() != null) {
            // a claim whose due is above it cannot be opened with an empty note (blank: none)
            String text = r.noteThreshold().strip();
            BigDecimal value = text.isEmpty() ? null : new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
            record(sheet, by, SheetSettings.NOTE_THRESHOLD, noteThresholdFrom,
                    value == null ? null : value.toPlainString());
        }
        if (r.reviewThreshold() != null) {
            // a claim whose due is above the one in force on its date goes to REVIEW when opened (blank: none)
            String text = r.reviewThreshold().strip();
            BigDecimal value = text.isEmpty() ? null : new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
            record(sheet, by, SheetSettings.REVIEW_THRESHOLD, reviewThresholdFrom,
                    value == null ? null : value.toPlainString());
        }
        if (r.graceDays() != null) {
            // not dated: an open period is closed once its to-date plus them is before the today
            String text = r.graceDays().strip();
            String value = text.isEmpty() ? null : Integer.valueOf(text).toString();
            settings.recordUndated(sheetId, SheetSettings.GRACE_DAYS, value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key="
                    + SheetSettings.GRACE_DAYS + " value=" + (value == null ? "" : value));
        }
        if (r.proofKinds() != null) {
            // not dated: while set, a claim above the proof threshold needs a proof of each kind (blank: none)
            String value = String.join(",", List.of(r.proofKinds().strip().split("\\s*,\\s*")));
            value = value.isEmpty() ? null : value;
            sheet.setProofKinds(value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key="
                    + SheetSettings.PROOF_KINDS + " value=" + (value == null ? "" : value));
        }
        if (r.escalateAfter() != null) {
            // not dated: a claim reminded at least this many days after its previous reminder is escalated (blank: off)
            String text = r.escalateAfter().strip();
            String value = text.isEmpty() ? null : Integer.valueOf(text).toString();
            settings.recordUndated(sheetId, SheetSettings.ESCALATE_AFTER, value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key="
                    + SheetSettings.ESCALATE_AFTER + " value=" + (value == null ? "" : value));
        }
        if (r.reviewSla() != null) {
            // not dated: a REVIEW claim whose review day plus this many days is before the today is review-late (blank: none)
            String text = r.reviewSla().strip();
            String value = text.isEmpty() ? null : Integer.valueOf(text).toString();
            settings.recordUndated(sheetId, SheetSettings.REVIEW_SLA, value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key="
                    + SheetSettings.REVIEW_SLA + " value=" + (value == null ? "" : value));
        }
        if (r.pendingSla() != null) {
            // not dated: a PENDING claim whose pending day plus this many days is before the today is pending-late (blank: none)
            String text = r.pendingSla().strip();
            String value = text.isEmpty() ? null : Integer.valueOf(text).toString();
            settings.recordUndated(sheetId, SheetSettings.PENDING_SLA, value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key="
                    + SheetSettings.PENDING_SLA + " value=" + (value == null ? "" : value));
        }
        if (r.maxOpen() != null) {
            // not dated: opening a claim is refused when its person already has this many OPEN or PENDING claims (blank: none)
            String text = r.maxOpen().strip();
            String value = text.isEmpty() ? null : Integer.valueOf(text).toString();
            settings.recordUndated(sheetId, SheetSettings.MAX_OPEN, value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key="
                    + SheetSettings.MAX_OPEN + " value=" + (value == null ? "" : value));
        }
        for (String[] score : new String[][] {
                { SheetSettings.SCORE_MID, r.scoreMid() }, { SheetSettings.SCORE_HIGH, r.scoreHigh() } }) {
            if (score[1] != null) {
                // not dated: the score thresholds that band each person (blank: none)
                String text = score[1].strip();
                String value = text.isEmpty() ? null : Integer.valueOf(text).toString();
                settings.recordUndated(sheetId, score[0], value);
                audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key="
                        + score[0] + " value=" + (value == null ? "" : value));
            }
        }
        if (r.scoreLog() != null) {
            // not dated: while on, a change of the sheet's today writes each person's score (blank: off)
            String value = r.scoreLog().strip().isEmpty() ? null : "on";
            settings.recordUndated(sheetId, SheetSettings.SCORE_LOG, value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key="
                    + SheetSettings.SCORE_LOG + " value=" + (value == null ? "" : value));
        }
        if (r.alertThreshold() != null) {
            // not dated: a person whose due-total crosses above it is alerted (blank: off)
            String text = r.alertThreshold().strip();
            BigDecimal value = text.isEmpty() ? null : new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
            settings.recordUndated(sheetId, SheetSettings.ALERT_THRESHOLD, value == null ? null : value.toPlainString());
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key="
                    + SheetSettings.ALERT_THRESHOLD + " value=" + (value == null ? "" : value.toPlainString()));
        }
        if (r.defaultGrade() != null) {
            // not dated: the grade a person added by the quick-add bar, or by an import line with a
            // blank grade, takes (blank: A); changing it changes no one
            String text = r.defaultGrade().strip();
            settings.recordUndated(sheetId, SheetSettings.DEFAULT_GRADE, text.isEmpty() ? null : text);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key="
                    + SheetSettings.DEFAULT_GRADE + " value=" + text);
        }
        if (fiscalStart != null) {
            // not dated: names the fiscal year each period falls in
            settings.recordUndated(sheetId, SheetSettings.FISCAL_START_MONTH, fiscalStart.toString());
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key="
                    + SheetSettings.FISCAL_START_MONTH + " value=" + fiscalStart);
        }
        if (r.parent() != null) {
            // not dated: a grade with no rate in force on a date takes the parent's (and up), so dues move
            Rollup.Snapshot before = rollup.snapshot(sheetId);
            parents.set(sheetId, parent);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key=parent value="
                    + (parent == null ? "" : parent));
            rollup.recordChanges(sheetId, by, before);
        }
        if (r.pot() != null) {
            // not dated: each balanced pool shares it out among its members (blank: none); a cut
            // counts against the cap, so the rollup lines follow it
            String text = r.pot().strip();
            BigDecimal value = text.isEmpty() ? null : new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
            Rollup.Snapshot before = rollup.snapshot(sheetId);
            sheet.setPot(value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key=pot value="
                    + (value == null ? "" : value.toPlainString()));
            rollup.recordChanges(sheetId, by, before);
        }
        // a grade's grace days (blank: none): they put off when its claims are overdue and their late
        // charges, so the rollup lines follow them
        saveGradeGrace(sheet, by, "A", r.graceA(), graceAFrom);
        saveGradeGrace(sheet, by, "B", r.graceB(), graceBFrom);
        saveGradeGrace(sheet, by, "C", r.graceC(), graceCFrom);
        // the permission matrix: not dated, so its audit line never carries a from-date
        for (Map.Entry<String, String> e : perms.entrySet()) {
            String key = SheetSettings.PERM + e.getKey();
            String value = e.getValue().isEmpty() ? null : e.getValue();
            settings.recordUndated(sheetId, key, value);
            audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + by + " key=" + key + " value="
                    + e.getValue());
        }
    }

    /**
     * Puts the action's permission given (null: left out) as it is to be kept: its roles, outer
     * spaces dropped and each named once, joined by commas; "" when blank. A role other than clerk
     * or steward is refused (400).
     */
    private static void putPerm(Map<String, String> perms, String action, String text) {
        if (text == null) {
            return;
        }
        List<String> named = new ArrayList<>();
        for (String part : text.split(",", -1)) {
            String label = part.strip();
            if (label.isEmpty() && text.isBlank()) {
                continue;
            }
            if (Role.of(label) == null || Role.of(label) == Role.VIEWER) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such role: " + label);
            }
            if (!named.contains(label)) {
                named.add(label);
            }
        }
        perms.put(action, String.join(",", named));
    }

    /**
     * The roles that may take the action: those the permission matrix names for it, or when its
     * entry is blank the standing rule (open, settle, void and close by clerk and steward; reassign
     * and reopen by steward; today by anyone but a viewer).
     */
    @Transactional(readOnly = true)
    public Set<Role> rolesFor(String sheetId, String action) {
        String value = settings.undatedValue(sheetId, SheetSettings.PERM + action);
        if (value == null || value.isBlank()) {
            return action.equals("reassign") || action.equals("reopen") ? EnumSet.of(Role.STEWARD)
                    : EnumSet.of(Role.CLERK, Role.STEWARD, Role.RESTRICTED);
        }
        Set<Role> allowed = EnumSet.noneOf(Role.class);
        for (String part : value.split(",")) {
            Role role = Role.of(part);
            // a viewer changes nothing, whatever the matrix names
            if (role != null && role != Role.VIEWER) {
                allowed.add(role);
            }
        }
        return allowed;
    }

    /** Refuses (403) a user whose role the permission matrix does not allow the action. */
    public void refuseUnlessAllowed(String sheetId, String user, String action, String what) {
        Role role = roleOf(sheetId, user);
        if (!rolesFor(sheetId, action).contains(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "a " + role.label() + " may not " + what);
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

    private void saveGradeMoney(Sheet sheet, String by, String key, String text, LocalDate from) {
        if (text == null) {
            return;
        }
        String stripped = text.strip();
        BigDecimal value = stripped.isEmpty() ? null : new BigDecimal(stripped).setScale(2, RoundingMode.UNNECESSARY);
        record(sheet, by, key, from, value == null ? null : value.toPlainString());
    }

    private void saveGradeProofThreshold(Sheet sheet, String by, String grade, String threshold, LocalDate from) {
        if (threshold == null) {
            return;
        }
        String text = threshold.strip();
        BigDecimal value = text.isEmpty() ? null : new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
        record(sheet, by, SheetSettings.gradeProofThresholdKey(grade), from,
                value == null ? null : value.toPlainString());
    }

    private void saveGradeGrace(Sheet sheet, String by, String grade, String grace, LocalDate from) {
        if (grace == null) {
            return;
        }
        String text = grace.strip();
        Integer value = text.isEmpty() ? null : Integer.valueOf(text);
        Rollup.Snapshot before = rollup.snapshot(sheet.getId());
        record(sheet, by, SheetSettings.gradeGraceKey(grade), from, value == null ? null : value.toString());
        rollup.recordChanges(sheet.getId(), by, before);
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
        BigDecimal noteThreshold = settings.noteThresholdOn(sheetId, today);
        return new SettingsView(limit == null ? null : limit.toPlainString(),
                settings.floorOn(sheetId, today).toPlainString(), settings.termsOn(sheetId, today),
                settings.latePctOn(sheetId, today).toPlainString(),
                sheet.getPolicyDate() == null ? null : sheet.getPolicyDate().toString(),
                sheet.getPeriodNumberingFrom() == null ? null : sheet.getPeriodNumberingFrom().toString(),
                settings.gradeTermsOn(sheetId, "A", today), settings.gradeTermsOn(sheetId, "B", today),
                settings.gradeTermsOn(sheetId, "C", today), cap == null ? null : cap.toPlainString(),
                proofThreshold == null ? null : proofThreshold.toPlainString(),
                settings.graceDays(sheetId),
                settings.recorded(sheetId).stream()
                        .filter(r -> !r.getKey().startsWith(SheetSettings.PERM)
                                && !r.getKey().equals(SheetSettings.GRACE_DAYS)
                                && !r.getKey().equals(SheetSettings.ALERT_THRESHOLD)
                                && !r.getKey().equals(SheetSettings.ESCALATE_AFTER)
                                && !r.getKey().equals(SheetSettings.REVIEW_SLA)
                                && !r.getKey().equals(SheetSettings.PENDING_SLA)
                                && !r.getKey().equals(SheetSettings.MAX_OPEN)
                                && !r.getKey().equals(SheetSettings.SCORE_MID)
                                && !r.getKey().equals(SheetSettings.SCORE_HIGH)
                                && !r.getKey().equals(SheetSettings.SCORE_LOG)
                                && !r.getKey().equals(SheetSettings.FISCAL_START_MONTH)
                                && !r.getKey().equals(SheetSettings.DEFAULT_GRADE))
                        .map(r -> new SettingsView.Recorded(r.getKey(), r.getFrom().toString(), r.getValue()))
                        .toList(),
                permsView(sheetId),
                noteThreshold == null ? null : noteThreshold.toPlainString(),
                sheet.getEntryDate() == null ? null : sheet.getEntryDate().toString(),
                settings.gradeGraceOn(sheetId, "A", today), settings.gradeGraceOn(sheetId, "B", today),
                settings.gradeGraceOn(sheetId, "C", today),
                money(settings.gradeProofThresholdOn(sheetId, "A", today)),
                money(settings.gradeProofThresholdOn(sheetId, "B", today)),
                money(settings.gradeProofThresholdOn(sheetId, "C", today)),
                money(sheet.getPot()), parents.parentOf(sheetId),
                settings.fiscalStartMonth(sheetId), money(settings.alertThreshold(sheetId)),
                settings.valueOn(sheetId, SheetSettings.ROUNDING, today),
                money(settings.reviewThresholdOn(sheetId, today)),
                settings.escalateAfter(sheetId), settings.reviewSla(sheetId),
                settings.proofKinds(sheetId).isEmpty() ? null : String.join(",", settings.proofKinds(sheetId)),
                settings.defaultGradeSet(sheetId),
                money(settings.gradeClerkLimitOn(sheetId, "A", today)),
                money(settings.gradeClerkLimitOn(sheetId, "B", today)),
                money(settings.gradeClerkLimitOn(sheetId, "C", today)),
                settings.scoreMid(sheetId), settings.scoreHigh(sheetId),
                settings.scoreLog(sheetId) ? "on" : null, settings.maxOpen(sheetId),
                settings.pendingSla(sheetId),
                settings.policyVersions(sheetId).stream().map(LocalDate::toString).toList(),
                settings.policyChanges(sheetId).stream()
                        .map(c -> new SettingsView.Recorded(c.getKey(),
                                c.getFrom() == null ? null : c.getFrom().toString(), c.getValue()))
                        .toList());
    }

    private static String money(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    private Map<String, String> permsView(String sheetId) {
        Map<String, String> perms = new LinkedHashMap<>();
        for (String action : ACTIONS) {
            String value = settings.undatedValue(sheetId, SheetSettings.PERM + action);
            perms.put(action, value == null ? "" : value);
        }
        return perms;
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
     * The clerk limit in force for a claim, dated {@code date}, of a person of the grade (null:
     * none): the grade's own limit on the claim's date when one is set, else the sheet's; null for
     * no limit.
     */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimitFor(String sheetId, String grade, LocalDate date) {
        return settings.clerkLimitFor(sheetId, grade, date);
    }

    /**
     * Whether the user is a clerk settling a claim, dated {@code date}, of a person of the grade,
     * whose due is above the clerk limit in force on the claim's date. A steward settles anything;
     * a due of n/a (null) is within any limit.
     */
    public boolean isOverLimit(String sheetId, String user, String grade, LocalDate date, BigDecimal due) {
        if (due == null || roleOf(sheetId, user) == Role.STEWARD) {
            return false;
        }
        BigDecimal limit = clerkLimitFor(sheetId, grade, date);
        return limit != null && due.compareTo(limit) > 0;
    }

    /** Whether the user is a viewer of the sheet: one who sees everything and changes nothing. */
    @Transactional(readOnly = true)
    public boolean isViewer(String sheetId, String user) {
        return roleOf(sheetId, user) == Role.VIEWER;
    }

    /** Whether the sheet is archived: every change to it is refused. */
    public boolean isArchived(String sheetId) {
        return sheets.isArchived(sheetId);
    }

    /**
     * A steward archives the sheet: everything stays visible and every change after is refused.
     * Anyone else is refused (403); a sheet already archived is refused (409).
     */
    @Transactional
    public Sheet archive(String sheetId, String by) {
        refuseUnlessSteward(sheetId, by, "archive the sheet");
        Sheet archived = sheets.archive(sheetId);
        audit.recordOnCommit("SHEET_ARCHIVED sheet=" + sheetId + " by=" + by);
        return archived;
    }

    /** Refuses (403) a user who is not a steward of the sheet. */
    public void refuseUnlessSteward(String sheetId, String user, String what) {
        if (roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward may " + what);
        }
    }
}
