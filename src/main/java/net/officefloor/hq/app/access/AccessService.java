package net.officefloor.hq.app.access;

import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.claim.ProofKind;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.setting.DatedSettings;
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
    private final RollupService rollup;
    private final DatedSettings dated;
    private final PermissionRepository permissions;

    private static final List<String> GRADES = List.of("A", "B", "C");

    private final ViewerGuard viewers;
    private final DelegationRepository delegationStore;
    private final Delegations delegations;

    public AccessService(RoleRepository roles, SheetRepository sheets, Audit audit, RollupService rollup,
            DatedSettings dated, PermissionRepository permissions, ViewerGuard viewers,
            DelegationRepository delegationStore, Delegations delegations) {
        this.delegationStore = delegationStore;
        this.delegations = delegations;
        this.viewers = viewers;
        this.permissions = permissions;
        this.dated = dated;
        this.rollup = rollup;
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

    /** The user's role on the sheet: clerk unless assigned another; a steward while a delegation to
     *  the user holds the sheet's today. */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String user) {
        Role assigned = roles.findBySheetIdAndUser(sheetId, user.trim()).map(RoleAssignment::getRole).orElse(Role.clerk);
        if (assigned != Role.steward && delegations.actingFor(sheetId, user) != null) {
            return Role.steward;
        }
        return assigned;
    }

    /** The sheet's delegations of the steward role, in the order they were made. */
    @Transactional(readOnly = true)
    public List<Delegation> delegations(String sheetId) {
        sheet(sheetId);
        return delegationStore.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** A steward delegates the steward role to a user from a date (null: the sheet's today) to a
     *  date, inclusive. Refused for anyone but a steward (in their own right), and for a to-date
     *  before the from-date. */
    @Transactional
    public Delegation delegate(String sheetId, String by, String user, LocalDate from, LocalDate to) {
        Sheet sheet = sheet(sheetId);
        viewers.requireNotArchived(sheetId);
        if (!delegations.isSteward(sheetId, by)) {
            throw new ActionRefusedException("Only a steward may delegate the steward role");
        }
        String name = user == null ? "" : user.trim();
        if (name.isEmpty()) {
            throw new InvalidDelegationException("Give the user to delegate to");
        }
        LocalDate start = from == null ? sheet.getToday() : from;
        if (to == null) {
            throw new InvalidDelegationException("Give the to-date");
        }
        if (to.isBefore(start)) {
            throw new InvalidDelegationException("The to-date is before the from-date");
        }
        Delegation delegation = delegationStore.saveAndFlush(new Delegation(sheetId, name, by.trim(), start, to));
        audit.change("DELEGATED", sheetId, by, "user=" + name, "from=" + start, "to=" + to);
        return delegation;
    }

    /** Assign a role to a user name on the sheet. */
    @Transactional
    public RoleAssignment setRole(String sheetId, String by, String user, String roleName) {
        viewers.requireEditor(sheetId, by);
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

    /** The sheet's clerk limit: the one in force on the sheet's today; null for no limit. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return dated.clerkLimit(sheetId, sheet(sheetId).getToday());
    }

    /** Record the sheet's clerk limit (null: no limit) from a date (null: the sheet's today). */
    @Transactional
    public BigDecimal setClerkLimit(String sheetId, String by, BigDecimal limit, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        dated.record(sheetId, DatedSettings.CLERK_LIMIT, from == null ? sheet.getToday() : from,
                limit == null ? null : limit.setScale(2).toPlainString());
        audit.change("SETTING_CHANGED", sheetId, by, withFrom(from, "key=clerk-limit",
                "value=" + (limit == null ? "" : limit.toPlainString())));
        return limit;
    }

    /** Each grade's own clerk limit in force on the sheet's today, by grade; a grade not here has none. */
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> gradeClerkLimit(String sheetId) {
        LocalDate today = sheet(sheetId).getToday();
        Map<String, BigDecimal> byGrade = new LinkedHashMap<>();
        for (String grade : GRADES) {
            BigDecimal limit = dated.gradeClerkLimit(sheetId, grade, today);
            if (limit != null) {
                byGrade.put(grade, limit);
            }
        }
        return byGrade;
    }

    /** Record a grade's own clerk limit (null: blank, none) from a date (null: the sheet's today). A
     *  claim whose person's grade has a limit in force on the sheet's today uses it in place of the
     *  sheet's. */
    @Transactional
    public void setGradeClerkLimit(String sheetId, String by, String grade, BigDecimal limit, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        dated.record(sheetId, DatedSettings.gradeClerkLimit(grade), from == null ? sheet.getToday() : from,
                limit == null ? null : limit.setScale(2).toPlainString());
        audit.change("SETTING_CHANGED", sheetId, by, withFrom(from, "key=clerk-limit-" + grade,
                "value=" + (limit == null ? "" : limit.setScale(2).toPlainString())));
    }

    /** The fields of a SETTING_CHANGED line, with from=<date> at the end when a from-date was given. */
    private static String[] withFrom(LocalDate from, String... fields) {
        if (from == null) {
            return fields;
        }
        String[] all = java.util.Arrays.copyOf(fields, fields.length + 1);
        all[fields.length] = "from=" + from;
        return all;
    }

    /** Save the settings given: the clerk limit when `setLimit` (null: no limit), then the floor when
     *  not null, then the terms when not null, then the late percent when not null, then the policy
     *  date when `setPolicyDate` (null: blank), then the period numbering from-date when
     *  `setPeriodNumberingFrom` (null: blank), then each grade's own terms given, by grade (null:
     *  cleared, the grade then uses the sheet's terms), then the cap when `setCap` (null: none). Each
     *  dated one is recorded from its from-date in `from` (by key; absent: the sheet's today). */
    @Transactional
    public void saveSettings(String sheetId, String by, boolean setLimit, BigDecimal limit, BigDecimal floor,
            Integer terms, BigDecimal latePct, boolean setPolicyDate, LocalDate policyDate,
            boolean setPeriodNumberingFrom, LocalDate periodNumberingFrom, boolean setEntryDate,
            LocalDate entryDate, Map<String, Integer> termsByGrade,
            boolean setCap, BigDecimal cap, boolean setProofThreshold, BigDecimal proofThreshold,
            boolean setGraceDays, Integer graceDays, boolean setNoteThreshold, BigDecimal noteThreshold,
            Map<String, Integer> graceByGrade, Map<String, BigDecimal> proofThresholdByGrade,
            Map<String, LocalDate> from, Map<Action, String> perms, boolean setPot, BigDecimal pot,
            boolean setParent, String parent, Integer fiscalStartMonth, boolean setAlertThreshold,
            BigDecimal alertThreshold, boolean setRounding, String rounding, boolean setReviewThreshold,
            BigDecimal reviewThreshold, boolean setEscalateAfter, Integer escalateAfter,
            boolean setReviewSla, Integer reviewSla,
            boolean setPendingSla, Integer pendingSla, boolean setMaxOpen, Integer maxOpen, boolean setScoreMid, Integer scoreMid,
            boolean setScoreHigh, Integer scoreHigh, boolean setScoreLog, boolean scoreLog, boolean setProofKinds, String proofKinds,
            boolean setDefaultGrade, String defaultGrade, Map<String, BigDecimal> clerkLimitByGrade) {
        viewers.requireEditor(sheetId, by);
        sheet(sheetId);
        if (setParent) {
            checkedParent(sheetId, parent); // refused before any other setting is saved
        }
        if (setProofKinds) {
            checkedProofKinds(proofKinds); // refused before any other setting is saved
        }
        Map<Action, String> matrix = new java.util.EnumMap<>(Action.class);
        perms.forEach((action, roles) -> matrix.put(action, normalRoles(roles)));
        if (setLimit) {
            setClerkLimit(sheetId, by, limit, from.get(DatedSettings.CLERK_LIMIT));
        }
        clerkLimitByGrade.forEach((grade, gradeLimit) -> setGradeClerkLimit(sheetId, by, grade, gradeLimit,
                from.get(DatedSettings.gradeClerkLimit(grade))));
        if (floor != null) {
            setFloor(sheetId, by, floor, from.get(DatedSettings.FLOOR));
        }
        if (terms != null) {
            setTerms(sheetId, by, terms, from.get(DatedSettings.TERMS));
        }
        if (latePct != null) {
            setLatePct(sheetId, by, latePct, from.get(DatedSettings.LATE_PCT));
        }
        if (setPolicyDate) {
            setPolicyDate(sheetId, by, policyDate);
        }
        if (setPeriodNumberingFrom) {
            setPeriodNumberingFrom(sheetId, by, periodNumberingFrom);
        }
        if (setEntryDate) {
            setEntryDate(sheetId, by, entryDate);
        }
        termsByGrade.forEach((grade, days) ->
                setGradeTerms(sheetId, by, grade, days, from.get(DatedSettings.gradeTerms(grade))));
        if (setCap) {
            setCap(sheetId, by, cap, from.get(DatedSettings.CAP));
        }
        if (setProofThreshold) {
            setProofThreshold(sheetId, by, proofThreshold, from.get(DatedSettings.PROOF_THRESHOLD));
        }
        proofThresholdByGrade.forEach((grade, threshold) -> setGradeProofThreshold(sheetId, by, grade, threshold,
                from.get(DatedSettings.gradeProofThreshold(grade))));
        if (setGraceDays) {
            setGraceDays(sheetId, by, graceDays);
        }
        if (setEscalateAfter) {
            setEscalateAfter(sheetId, by, escalateAfter);
        }
        graceByGrade.forEach((grade, days) ->
                setGradeGrace(sheetId, by, grade, days, from.get(DatedSettings.gradeGrace(grade))));
        if (setNoteThreshold) {
            setNoteThreshold(sheetId, by, noteThreshold, from.get(DatedSettings.NOTE_THRESHOLD));
        }
        if (setRounding) {
            setRounding(sheetId, by, rounding, from.get(DatedSettings.ROUNDING));
        }
        if (setReviewThreshold) {
            setReviewThreshold(sheetId, by, reviewThreshold, from.get(DatedSettings.REVIEW_THRESHOLD));
        }
        if (setReviewSla) {
            setReviewSla(sheetId, by, reviewSla);
        }
        if (setPendingSla) {
            setPendingSla(sheetId, by, pendingSla);
        }
        if (setMaxOpen) {
            setMaxOpen(sheetId, by, maxOpen);
        }
        if (setScoreMid) {
            setScoreMid(sheetId, by, scoreMid);
        }
        if (setScoreHigh) {
            setScoreHigh(sheetId, by, scoreHigh);
        }
        if (setScoreLog) {
            setScoreLog(sheetId, by, scoreLog);
        }
        if (setProofKinds) {
            setProofKinds(sheetId, by, proofKinds);
        }
        if (setDefaultGrade) {
            setDefaultGrade(sheetId, by, defaultGrade);
        }
        if (setAlertThreshold) {
            setAlertThreshold(sheetId, by, alertThreshold);
        }
        if (setPot) {
            setPot(sheetId, by, pot);
        }
        if (setParent) {
            setParent(sheetId, by, parent);
        }
        if (fiscalStartMonth != null) {
            setFiscalStartMonth(sheetId, by, fiscalStartMonth);
        }
        matrix.forEach((action, roles) -> setPermission(sheetId, by, action, roles));
    }

    /** The sheet's parent sheet id; null when blank (none). */
    @Transactional(readOnly = true)
    public String parent(String sheetId) {
        return sheet(sheetId).getParentId();
    }

    /** Change the sheet's parent sheet (null: blank, none): a grade with no rate in force on a date
     *  here takes its ancestors' rate for that date. Refused for the sheet itself, a sheet with this
     *  one as an ancestor, and a sheet never loaded. Not dated. */
    @Transactional
    public String setParent(String sheetId, String by, String parent) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        String value = checkedParent(sheetId, parent);
        RollupService.Snapshot before = rollup.capture(sheetId);
        sheet.setParentId(value);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=parent", "value=" + (value == null ? "" : value));
        rollup.record(sheetId, by, before);
        return value;
    }

    /** The parent entered, trimmed (null when blank), refused (see {@link #setParent}) unless it may be the sheet's parent. */
    private String checkedParent(String sheetId, String parent) {
        String value = parent == null || parent.isBlank() ? null : parent.trim();
        if (value != null) {
            if (value.equals(sheetId)) {
                throw new InvalidParentException("A sheet cannot be its own parent");
            }
            if (sheets.findById(value).isEmpty()) {
                throw new InvalidParentException("No sheet " + value + " has been loaded");
            }
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (String id = value; id != null && seen.add(id);
                    id = sheets.findById(id).map(Sheet::getParentId).orElse(null)) {
                if (id.equals(sheetId)) {
                    throw new InvalidParentException("Sheet " + value + " has this sheet as an ancestor");
                }
            }
        }
        return value;
    }

    /** The sheet's pot; null when blank (none). */
    @Transactional(readOnly = true)
    public BigDecimal pot(String sheetId) {
        return sheet(sheetId).getPot();
    }

    /** Change the sheet's pot (null: blank, none): every balanced pool's members' cuts follow it. Not dated. */
    @Transactional
    public BigDecimal setPot(String sheetId, String by, BigDecimal pot) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        // the cuts follow the pot, and the cap covers each person's due-total plus their cut total
        RollupService.Snapshot before = rollup.capture(sheetId);
        BigDecimal value = pot == null ? null : pot.setScale(2);
        sheet.setPot(value);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=pot",
                "value=" + (value == null ? "" : value.toPlainString()));
        rollup.record(sheetId, by, before);
        return value;
    }

    /** The permission matrix as set, by action: each entry the roles (comma separated) that may take
     *  it, '' when blank (the standing rule). */
    @Transactional(readOnly = true)
    public Map<Action, String> permissions(String sheetId) {
        sheet(sheetId);
        Map<Action, String> matrix = new java.util.EnumMap<>(Action.class);
        for (Action action : Action.values()) {
            matrix.put(action, "");
        }
        for (Permission p : permissions.findBySheetId(sheetId)) {
            Action action = Action.of(p.getAction());
            if (action != null) {
                matrix.put(action, p.getRoles());
            }
        }
        return matrix;
    }

    /** Record the roles (comma separated; blank: the standing rule) that may take an action. Not dated. */
    @Transactional
    public void setPermission(String sheetId, String by, Action action, String roles) {
        viewers.requireEditor(sheetId, by);
        sheet(sheetId);
        String value = normalRoles(roles);
        Permission entry = permissions.findBySheetIdAndAction(sheetId, action.key()).orElse(null);
        if (value.isEmpty()) {
            if (entry != null) {
                permissions.delete(entry);
            }
        } else if (entry == null) {
            permissions.save(new Permission(sheetId, action.key(), value));
        } else {
            entry.setRoles(value);
        }
        permissions.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=perm-" + action.key(), "value=" + value);
    }

    /** A matrix entry as entered, each role trimmed, joined by commas; '' for blank. Refused when it
     *  names anything but a role. */
    private static String normalRoles(String roles) {
        if (roles == null || roles.isBlank()) {
            return "";
        }
        List<String> names = new java.util.ArrayList<>();
        for (String part : roles.split(",")) {
            String name = part.trim();
            if (Role.parse(name) == null) {
                throw new InvalidPermissionException("Not a role: " + name);
            }
            if (!names.contains(name)) {
                names.add(name);
            }
        }
        return String.join(",", names);
    }

    /** Whether the user's role may take the action: by the matrix entry, or the standing rule when blank. */
    @Transactional(readOnly = true)
    public boolean may(String sheetId, String user, Action action) {
        Role role = roleOf(sheetId, user);
        return permissions.findBySheetIdAndAction(sheetId, action.key())
                .map(p -> java.util.Arrays.stream(p.getRoles().split(",")).map(String::trim)
                        .anyMatch(r -> r.equals(role.name())))
                .orElse(action.standing().contains(role));
    }

    /** The sheet's proof threshold in force on its today; null for none. */
    @Transactional(readOnly = true)
    public BigDecimal proofThreshold(String sheetId) {
        return dated.proofThreshold(sheetId, sheet(sheetId).getToday());
    }

    /** Record the sheet's proof threshold (null: none) from a date (null: the sheet's today). A claim
     *  whose due is above the threshold in force on its date is settled or approved only with a proof. */
    @Transactional
    public BigDecimal setProofThreshold(String sheetId, String by, BigDecimal threshold, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        dated.record(sheetId, DatedSettings.PROOF_THRESHOLD, from == null ? sheet.getToday() : from,
                threshold == null ? null : threshold.setScale(2).toPlainString());
        audit.change("SETTING_CHANGED", sheetId, by, withFrom(from, "key=proof-threshold",
                "value=" + (threshold == null ? "" : threshold.toPlainString())));
        return threshold;
    }

    /** Each grade's own proof threshold in force on the sheet's today, by grade; a grade not here has none. */
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> gradeProofThreshold(String sheetId) {
        LocalDate today = sheet(sheetId).getToday();
        Map<String, BigDecimal> byGrade = new LinkedHashMap<>();
        for (String grade : GRADES) {
            BigDecimal threshold = dated.gradeProofThreshold(sheetId, grade, today);
            if (threshold != null) {
                byGrade.put(grade, threshold);
            }
        }
        return byGrade;
    }

    /** Record a grade's own proof threshold (null: blank, none) from a date (null: the sheet's today). A
     *  claim whose person's grade in force on its date has a threshold in force on that date uses it in
     *  place of the sheet's. */
    @Transactional
    public void setGradeProofThreshold(String sheetId, String by, String grade, BigDecimal threshold,
            LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        dated.record(sheetId, DatedSettings.gradeProofThreshold(grade), from == null ? sheet.getToday() : from,
                threshold == null ? null : threshold.setScale(2).toPlainString());
        audit.change("SETTING_CHANGED", sheetId, by, withFrom(from, "key=proof-threshold-" + grade,
                "value=" + (threshold == null ? "" : threshold.setScale(2).toPlainString())));
    }

    /** Whether a claim dated `date` with this due, whose person has `grade` on that date (null: none),
     *  needs a proof to be settled or approved: its due is above the proof threshold in force on its
     *  date for the grade (a due of n/a, or no threshold, never does). */
    @Transactional(readOnly = true)
    public boolean needsProof(String sheetId, String grade, LocalDate date, BigDecimal due) {
        BigDecimal threshold = dated.proofThresholdFor(sheetId, grade, date);
        return threshold != null && due != null && due.compareTo(threshold) > 0;
    }

    /** The sheet's note threshold in force on its today; null for none. */
    @Transactional(readOnly = true)
    public BigDecimal noteThreshold(String sheetId) {
        return dated.noteThreshold(sheetId, sheet(sheetId).getToday());
    }

    /** Record the sheet's note threshold (null: none) from a date (null: the sheet's today). A claim
     *  whose due is above the threshold in force on its date is opened only with a note. */
    @Transactional
    public BigDecimal setNoteThreshold(String sheetId, String by, BigDecimal threshold, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        dated.record(sheetId, DatedSettings.NOTE_THRESHOLD, from == null ? sheet.getToday() : from,
                threshold == null ? null : threshold.setScale(2).toPlainString());
        audit.change("SETTING_CHANGED", sheetId, by, withFrom(from, "key=note-threshold",
                "value=" + (threshold == null ? "" : threshold.toPlainString())));
        return threshold;
    }

    /** Whether a claim dated `date` with this due needs a note to be opened: its due is above the note
     *  threshold in force on its date (a due of n/a, or no threshold, never does). */
    @Transactional(readOnly = true)
    public boolean needsNote(String sheetId, LocalDate date, BigDecimal due) {
        BigDecimal threshold = dated.noteThreshold(sheetId, date);
        return threshold != null && due != null && due.compareTo(threshold) > 0;
    }

    /** The sheet's review threshold in force on its today; null for none. */
    @Transactional(readOnly = true)
    public BigDecimal reviewThreshold(String sheetId) {
        return dated.reviewThreshold(sheetId, sheet(sheetId).getToday());
    }

    /** Record the sheet's review threshold (null: none) from a date (null: the sheet's today). A claim
     *  whose due is above the threshold in force on its date goes to REVIEW when opened. */
    @Transactional
    public BigDecimal setReviewThreshold(String sheetId, String by, BigDecimal threshold, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        dated.record(sheetId, DatedSettings.REVIEW_THRESHOLD, from == null ? sheet.getToday() : from,
                threshold == null ? null : threshold.setScale(2).toPlainString());
        audit.change("SETTING_CHANGED", sheetId, by, withFrom(from, "key=review-threshold",
                "value=" + (threshold == null ? "" : threshold.setScale(2).toPlainString())));
        return threshold;
    }

    /** Whether a claim dated `date` with this due goes to REVIEW when opened: its due is above the
     *  review threshold in force on its date (a due of n/a, or no threshold, never does). */
    @Transactional(readOnly = true)
    public boolean needsReview(String sheetId, LocalDate date, BigDecimal due) {
        BigDecimal threshold = dated.reviewThreshold(sheetId, date);
        return threshold != null && due != null && due.compareTo(threshold) > 0;
    }

    /** Each grade's own terms in force on the sheet's today, by grade; a grade not here uses the
     *  sheet's terms. */
    @Transactional(readOnly = true)
    public Map<String, Integer> gradeTerms(String sheetId) {
        LocalDate today = sheet(sheetId).getToday();
        Map<String, Integer> byGrade = new LinkedHashMap<>();
        for (String grade : GRADES) {
            Integer days = dated.gradeTerms(sheetId, grade, today);
            if (days != null) {
                byGrade.put(grade, days);
            }
        }
        return byGrade;
    }

    /** Record a grade's own terms (null: cleared, the grade then uses the sheet's terms) from a date
     *  (null: the sheet's today). A claim's due-by is fixed when it is created, by the terms in force
     *  on its date. */
    @Transactional
    public void setGradeTerms(String sheetId, String by, String grade, Integer days, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        dated.record(sheetId, DatedSettings.gradeTerms(grade), from == null ? sheet.getToday() : from,
                days == null ? null : days.toString());
        audit.change("SETTING_CHANGED", sheetId, by, withFrom(from, "key=terms-" + grade,
                "value=" + (days == null ? "" : days)));
    }

    /** The terms in force on the date for a grade: its own when set then, else the sheet's; the
     *  sheet's for no grade. */
    @Transactional(readOnly = true)
    public int termsFor(String sheetId, String grade, LocalDate date) {
        return dated.termsFor(sheetId, grade, date);
    }

    /** Each grade's grace days in force on the sheet's today, by grade; a grade not here has none. */
    @Transactional(readOnly = true)
    public Map<String, Integer> gradeGrace(String sheetId) {
        LocalDate today = sheet(sheetId).getToday();
        Map<String, Integer> byGrade = new LinkedHashMap<>();
        for (String grade : GRADES) {
            Integer days = dated.gradeGrace(sheetId, grade, today);
            if (days != null) {
                byGrade.put(grade, days);
            }
        }
        return byGrade;
    }

    /** Record a grade's grace days (null: blank, none) from a date (null: the sheet's today). A claim
     *  whose person's grade in force on its date has grace in force on that date is overdue only once
     *  its due-by plus the grace is before the sheet's today, and its late charge counts from there. */
    @Transactional
    public void setGradeGrace(String sheetId, String by, String grade, Integer days, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        RollupService.Snapshot before = rollup.capture(sheetId);
        dated.record(sheetId, DatedSettings.gradeGrace(grade), from == null ? sheet.getToday() : from,
                days == null ? null : days.toString());
        audit.change("SETTING_CHANGED", sheetId, by, withFrom(from, "key=grace-" + grade,
                "value=" + (days == null ? "" : days)));
        rollup.record(sheetId, by, before);
    }

    /** The sheet's fiscal year start month (1 to 12). */
    @Transactional(readOnly = true)
    public int fiscalStartMonth(String sheetId) {
        return sheet(sheetId).getFiscalStartMonth();
    }

    /** Change the sheet's fiscal year start month (1 to 12). Not dated. */
    @Transactional
    public int setFiscalStartMonth(String sheetId, String by, int month) {
        viewers.requireEditor(sheetId, by);
        if (month < 1 || month > 12) {
            throw new InvalidFiscalStartMonthException(month);
        }
        Sheet sheet = sheet(sheetId);
        sheet.setFiscalStartMonth(month);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=fiscal-start-month", "value=" + month);
        return month;
    }

    /** The sheet's grace days; null when blank (off). */
    @Transactional(readOnly = true)
    public Integer graceDays(String sheetId) {
        return sheet(sheetId).getGraceDays();
    }

    /** Change the sheet's grace days (null: blank, off). Not dated: periods are closed by it only
     *  when the sheet's today is next changed. */
    @Transactional
    public Integer setGraceDays(String sheetId, String by, Integer days) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        sheet.setGraceDays(days);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=grace-days", "value=" + (days == null ? "" : days));
        return days;
    }

    /** The sheet's escalation gap in days; null when blank (off). */
    @Transactional(readOnly = true)
    public Integer escalateAfter(String sheetId) {
        return sheet(sheetId).getEscalateAfter();
    }

    /** Change the sheet's escalation gap (null: blank, off). Not dated. */
    @Transactional
    public Integer setEscalateAfter(String sheetId, String by, Integer days) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        sheet.setEscalateAfter(days);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=escalate-after", "value=" + (days == null ? "" : days));
        return days;
    }

    /** The sheet's review SLA in days; null when blank (none). */
    @Transactional(readOnly = true)
    public Integer reviewSla(String sheetId) {
        return sheet(sheetId).getReviewSla();
    }

    /** Change the sheet's review SLA (null: blank, none). Not dated. A REVIEW claim whose review day
     *  plus these days is before the sheet's today is review-late. */
    @Transactional
    public Integer setReviewSla(String sheetId, String by, Integer days) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        sheet.setReviewSla(days);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=review-sla", "value=" + (days == null ? "" : days));
        return days;
    }

    /** The sheet's pending SLA in days; null when blank (none). */
    @Transactional(readOnly = true)
    public Integer pendingSla(String sheetId) {
        return sheet(sheetId).getPendingSla();
    }

    /** Change the sheet's pending SLA (null: blank, none). Not dated. A PENDING claim whose pending day
     *  plus these days is before the sheet's today is pending-late. */
    @Transactional
    public Integer setPendingSla(String sheetId, String by, Integer days) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        sheet.setPendingSla(days);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=pending-sla", "value=" + (days == null ? "" : days));
        return days;
    }

    /** The most OPEN or PENDING claims a person may have on the sheet; null when blank (none). */
    @Transactional(readOnly = true)
    public Integer maxOpen(String sheetId) {
        return sheet(sheetId).getMaxOpen();
    }

    /** Change the most OPEN or PENDING claims a person may have (null: blank, none). Not dated. Opening
     *  a claim whose person already has that many is refused. */
    @Transactional
    public Integer setMaxOpen(String sheetId, String by, Integer count) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        sheet.setMaxOpen(count);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=max-open", "value=" + (count == null ? "" : count));
        return count;
    }

    /** The sheet's mid score threshold; null when blank. */
    @Transactional(readOnly = true)
    public Integer scoreMid(String sheetId) {
        return sheet(sheetId).getScoreMid();
    }

    /** Change the sheet's mid score threshold (null: blank). Not dated. */
    @Transactional
    public Integer setScoreMid(String sheetId, String by, Integer value) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        sheet.setScoreMid(value);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=score-mid", "value=" + (value == null ? "" : value));
        return value;
    }

    /** The sheet's high score threshold; null when blank. */
    @Transactional(readOnly = true)
    public Integer scoreHigh(String sheetId) {
        return sheet(sheetId).getScoreHigh();
    }

    /** Change the sheet's high score threshold (null: blank). Not dated. */
    @Transactional
    public Integer setScoreHigh(String sheetId, String by, Integer value) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        sheet.setScoreHigh(value);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=score-high", "value=" + (value == null ? "" : value));
        return value;
    }

    /** Whether the sheet's score log switch is on. */
    @Transactional(readOnly = true)
    public boolean scoreLog(String sheetId) {
        return sheet(sheetId).isScoreLog();
    }

    /** Turn the sheet's score log switch on or off (blank). Not dated. */
    @Transactional
    public boolean setScoreLog(String sheetId, String by, boolean on) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        sheet.setScoreLog(on);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=score-log", "value=" + (on ? "on" : ""));
        return on;
    }

    /** The sheet's default grade as set; null when blank (A). */
    @Transactional(readOnly = true)
    public String defaultGradeSetting(String sheetId) {
        return sheet(sheetId).getDefaultGrade();
    }

    /** The grade a person added by the quick-add bar, or by an import line with a blank grade, takes:
     *  the sheet's default grade, A when blank. */
    @Transactional(readOnly = true)
    public String defaultGrade(String sheetId) {
        String grade = sheets.findById(sheetId).map(Sheet::getDefaultGrade).orElse(null);
        return grade == null ? DEFAULT_GRADE : grade;
    }

    /** The grade taken while the sheet's default grade is blank. */
    public static final String DEFAULT_GRADE = "A";

    /** Change the sheet's default grade (null or blank: A); one of A, B or C. Not dated. Changes no
     *  one's grade. */
    @Transactional
    public String setDefaultGrade(String sheetId, String by, String grade) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        String value = grade == null || grade.isBlank() ? null : grade.trim().toUpperCase();
        if (value != null && !value.matches("[ABC]")) {
            throw new IllegalArgumentException("Not a grade of A, B or C: " + grade);
        }
        sheet.setDefaultGrade(value);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=default-grade", "value=" + (value == null ? "" : value));
        return value;
    }

    /** The sheet's proof kinds, comma separated; null when blank (none). */
    @Transactional(readOnly = true)
    public String proofKinds(String sheetId) {
        return sheet(sheetId).getProofKinds();
    }

    /** The sheet's proof kinds, in order; empty when none. */
    @Transactional(readOnly = true)
    public List<ProofKind> proofKindList(String sheetId) {
        List<ProofKind> kinds = ProofKind.listOf(sheet(sheetId).getProofKinds());
        return kinds == null ? List.of() : kinds;
    }

    /** The proof kinds as entered, normalised (each kind once, in order, comma separated); null when
     *  blank. Refused for a list naming anything but receipt or photo. */
    public static String checkedProofKinds(String list) {
        List<ProofKind> kinds = ProofKind.listOf(list);
        if (kinds == null) {
            throw new InvalidProofKindsException(list);
        }
        return kinds.isEmpty() ? null : String.join(",", kinds.stream().map(ProofKind::key).toList());
    }

    /** Change the sheet's proof kinds (null: blank, none). Not dated. While set, a claim above the proof
     *  threshold needs at least one proof of each listed kind before it is settled or approved. */
    @Transactional
    public String setProofKinds(String sheetId, String by, String list) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        String value = checkedProofKinds(list);
        sheet.setProofKinds(value);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=proof-kinds", "value=" + (value == null ? "" : value));
        return value;
    }

    /** The sheet's alert threshold; null when blank (off). */
    @Transactional(readOnly = true)
    public BigDecimal alertThreshold(String sheetId) {
        return sheet(sheetId).getAlertThreshold();
    }

    /** Change the sheet's alert threshold (null: blank, off). Not dated. A person is alerted only
     *  when a later change takes their due-total above it. */
    @Transactional
    public BigDecimal setAlertThreshold(String sheetId, String by, BigDecimal threshold) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        BigDecimal value = threshold == null ? null : threshold.setScale(2);
        sheet.setAlertThreshold(value);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=alert-threshold",
                "value=" + (value == null ? "" : value.toPlainString()));
        return value;
    }

    /** The sheet's period numbering from-date; null when blank (off). */
    @Transactional(readOnly = true)
    public LocalDate periodNumberingFrom(String sheetId) {
        return sheet(sheetId).getPeriodNumberingFrom();
    }

    /** Change the sheet's period numbering from-date (null: blank, off). Only claims opened from now
     *  on follow it: numbers already given are kept. */
    @Transactional
    public LocalDate setPeriodNumberingFrom(String sheetId, String by, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        sheet.setPeriodNumberingFrom(from);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=period-numbering-from",
                "value=" + (from == null ? "" : from.toString()));
        return from;
    }

    /** The sheet's entry date; null when blank (off). */
    @Transactional(readOnly = true)
    public LocalDate entryDate(String sheetId) {
        return sheet(sheetId).getEntryDate();
    }

    /** Change the sheet's entry date (null: blank, off): while set, the default date of a new claim. */
    @Transactional
    public LocalDate setEntryDate(String sheetId, String by, LocalDate date) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        sheet.setEntryDate(date);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=entry-date",
                "value=" + (date == null ? "" : date.toString()));
        return date;
    }

    /** The sheet's policy date as set; null when blank (the sheet's today is then in force). */
    @Transactional(readOnly = true)
    public LocalDate policyDate(String sheetId) {
        return sheet(sheetId).getPolicyDate();
    }

    /** Change the sheet's policy date (null: blank); every live figure's rounding follows it. */
    @Transactional
    public LocalDate setPolicyDate(String sheetId, String by, LocalDate policyDate) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        RollupService.Snapshot before = rollup.capture(sheetId);
        sheet.setPolicyDate(policyDate);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=policy-date",
                "value=" + (policyDate == null ? "" : policyDate.toString()));
        rollup.record(sheetId, by, before);
        return policyDate;
    }

    /** The sheet's cap in force on its today: the most a person's due-total may be; null for none. */
    @Transactional(readOnly = true)
    public BigDecimal cap(String sheetId) {
        return dated.cap(sheetId, sheet(sheetId).getToday());
    }

    /** The cap's recorded values on the sheet, earliest from-date first. */
    @Transactional(readOnly = true)
    public List<DatedSettings.Step> capHistory(String sheetId) {
        sheet(sheetId);
        return dated.history(sheetId, DatedSettings.CAP);
    }

    /** The sheet's policy versions, in the order made: every change to a policy setting (the rounding
     *  mode, the floor, the cap, the terms, the late percent or the clerk limit) is a new one. */
    @Transactional(readOnly = true)
    public List<net.officefloor.hq.app.setting.PolicyVersion> policyVersions(String sheetId) {
        sheet(sheetId);
        return dated.policyVersions(sheetId);
    }

    /** Record the sheet's cap (null: none) from a date (null: the sheet's today); every due-total
     *  (and so every total of them) follows the cap in force on the date of the person's latest claim that counts. */
    @Transactional
    public BigDecimal setCap(String sheetId, String by, BigDecimal cap, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        RollupService.Snapshot before = rollup.capture(sheetId);
        dated.record(sheetId, DatedSettings.CAP, from == null ? sheet.getToday() : from,
                cap == null ? null : cap.setScale(2).toPlainString());
        audit.change("SETTING_CHANGED", sheetId, by,
                withFrom(from, "key=cap", "value=" + (cap == null ? "" : cap.toPlainString())));
        rollup.record(sheetId, by, before);
        return cap;
    }

    /** The sheet's late percent in force on its today. */
    @Transactional(readOnly = true)
    public BigDecimal latePct(String sheetId) {
        return dated.latePct(sheetId, sheet(sheetId).getToday());
    }

    /** Record the sheet's late percent from a date (null: the sheet's today); a claim's late charge
     *  follows the late percent in force on its date. */
    @Transactional
    public BigDecimal setLatePct(String sheetId, String by, BigDecimal latePct, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        RollupService.Snapshot before = rollup.capture(sheetId);
        dated.record(sheetId, DatedSettings.LATE_PCT, from == null ? sheet.getToday() : from,
                latePct.setScale(2).toPlainString());
        audit.change("SETTING_CHANGED", sheetId, by,
                withFrom(from, "key=late-pct", "value=" + latePct.setScale(2).toPlainString()));
        rollup.record(sheetId, by, before);
        return latePct;
    }

    /** The sheet's terms in force on its today. */
    @Transactional(readOnly = true)
    public int terms(String sheetId) {
        return dated.terms(sheetId, sheet(sheetId).getToday());
    }

    /** Record the sheet's terms from a date (null: the sheet's today); a claim's due-by is fixed when
     *  it is created, by the terms in force on its date. */
    @Transactional
    public int setTerms(String sheetId, String by, int terms, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        dated.record(sheetId, DatedSettings.TERMS, from == null ? sheet.getToday() : from, Integer.toString(terms));
        audit.change("SETTING_CHANGED", sheetId, by, withFrom(from, "key=terms", "value=" + terms));
        return terms;
    }

    /** The sheet's rounding mode in force on its today; null for none. */
    @Transactional(readOnly = true)
    public String rounding(String sheetId) {
        return dated.rounding(sheetId, sheet(sheetId).getToday());
    }

    /** Record the sheet's rounding mode (half-up or half-even; null: none) from a date (null: the
     *  sheet's today); a claim with a mode in force on its date rounds its live figures by it, one with
     *  none by the policy date. */
    @Transactional
    public String setRounding(String sheetId, String by, String rounding, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        RollupService.Snapshot before = rollup.capture(sheetId);
        dated.record(sheetId, DatedSettings.ROUNDING, from == null ? sheet.getToday() : from, rounding);
        audit.change("SETTING_CHANGED", sheetId, by,
                withFrom(from, "key=rounding", "value=" + (rounding == null ? "" : rounding)));
        rollup.record(sheetId, by, before);
        return rounding;
    }

    /** The sheet's floor in force on its today. */
    @Transactional(readOnly = true)
    public BigDecimal floor(String sheetId) {
        return dated.floor(sheetId, sheet(sheetId).getToday());
    }

    /** Record the sheet's floor from a date (null: the sheet's today); a claim's live due follows the
     *  floor in force on its date. */
    @Transactional
    public BigDecimal setFloor(String sheetId, String by, BigDecimal floor, LocalDate from) {
        viewers.requireEditor(sheetId, by);
        Sheet sheet = sheet(sheetId);
        RollupService.Snapshot before = rollup.capture(sheetId);
        dated.record(sheetId, DatedSettings.FLOOR, from == null ? sheet.getToday() : from,
                floor.setScale(2).toPlainString());
        audit.change("SETTING_CHANGED", sheetId, by,
                withFrom(from, "key=floor", "value=" + floor.setScale(2).toPlainString()));
        rollup.record(sheetId, by, before);
        return floor;
    }

    /** Whether the user may settle a claim of this due, whose person has `grade` (null: none), outright:
     *  a due of n/a (null) is within any limit, and a steward settles anything; a clerk's settle above
     *  the limit in force on the claim's `date` (the grade's own then when set, else the sheet's) waits for
     *  approval. */
    @Transactional(readOnly = true)
    public boolean maySettle(String sheetId, String user, String grade, LocalDate date, BigDecimal due) {
        BigDecimal limit = dated.clerkLimitFor(sheetId, grade, date == null ? sheet(sheetId).getToday() : date);
        if (limit == null || due == null || due.compareTo(limit) <= 0) {
            return true;
        }
        return roleOf(sheetId, user) == Role.steward;
    }
}
