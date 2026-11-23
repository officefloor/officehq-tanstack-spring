package net.officefloor.hq.app.access;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.sheet.ArchiveRefusedException;
import net.officefloor.hq.app.sheet.DatedSettings;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's roles (clerk or steward, by user name), its dated settings (clerk limit, floor, terms, late percent, cap) and its policy date. */
@Service
public class AccessService {

    private final SheetRoleRepository roles;
    private final SheetPermissionRepository permissions;
    private final SheetRepository sheets;
    private final Audit audit;
    private final SheetService sheetService;
    private final DelegationRepository delegationRepository;
    private final Delegations delegations;

    public AccessService(SheetRoleRepository roles, SheetPermissionRepository permissions, SheetRepository sheets,
            Audit audit, SheetService sheetService, DelegationRepository delegationRepository,
            Delegations delegations) {
        this.delegationRepository = delegationRepository;
        this.delegations = delegations;
        this.permissions = permissions;
        this.sheetService = sheetService;
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The roles assigned on the sheet, by user name. */
    @Transactional(readOnly = true)
    public List<SheetRole> roles(String sheet) {
        requireSheet(sheet);
        return roles.findBySheetIdOrderByUserName(sheet);
    }

    /**
     * The role the user acts in on the sheet, in every rule: a steward while a delegation of the
     * steward role to them is in force on the sheet's today, else the role assigned.
     */
    @Transactional(readOnly = true)
    public Role roleOf(String sheet, String user) {
        if (delegations.inForce(sheet, user).isPresent()) {
            return Role.steward;
        }
        return assignedRoleOf(sheet, user);
    }

    /** The user's role as assigned on the sheet: clerk unless assigned otherwise. */
    @Transactional(readOnly = true)
    public Role assignedRoleOf(String sheet, String user) {
        return roles.findBySheetIdAndUserName(sheet, user.strip()).map(SheetRole::getRole).orElse(Role.clerk);
    }

    /** Every delegation of the steward role made on the sheet, in the order they were made. */
    @Transactional(readOnly = true)
    public List<Delegation> delegations(String sheet) {
        requireSheet(sheet);
        return delegationRepository.findBySheetIdOrderByIdAsc(sheet);
    }

    /**
     * Delegates the steward role to the user name for the from-date (null: the sheet's today) to
     * the to-date (null: the from-date), inclusive, by the sheet's today, writing DELEGATED. Refused
     * unless the user delegating is a steward by assignment (a delegate may not delegate further),
     * or when the to-date is before the from-date.
     */
    @Transactional
    public Delegation delegate(String sheet, String user, String name, LocalDate from, LocalDate to) {
        Sheet s = requireSheet(sheet);
        String by = user.strip();
        if (assignedRoleOf(sheet, by) != Role.steward) {
            throw new DelegationRefusedException("Only a steward may delegate the steward role");
        }
        String who = name.strip();
        LocalDate start = from != null ? from : s.getToday();
        LocalDate end = to != null ? to : start;
        if (end.isBefore(start)) {
            throw new DelegationRefusedException("The to-date " + end + " is before the from-date " + start);
        }
        Delegation d = delegationRepository.saveAndFlush(new Delegation(sheet, who, by, start, end));
        audit.recordOnCommit("DELEGATED sheet=" + sheet + " by=" + by + " user=" + who + " from=" + start
                + " to=" + end);
        return d;
    }

    /** Assigns the role to the user name, writing ROLE_SET. */
    @Transactional
    public SheetRole setRole(String sheet, String user, String name, Role role) {
        requireSheet(sheet);
        String who = name.strip();
        SheetRole r = roles.findBySheetIdAndUserName(sheet, who).orElse(null);
        if (r == null) {
            r = roles.saveAndFlush(new SheetRole(sheet, who, role));
        } else {
            r.setRole(role);
            roles.flush();
        }
        audit.recordOnCommit("ROLE_SET sheet=" + sheet + " by=" + user.strip() + " user=" + who + " role=" + role);
        return r;
    }

    /** The sheet's dated settings. */
    @Transactional(readOnly = true)
    public DatedSettings settings(String sheet) {
        requireSheet(sheet);
        return sheetService.settings(sheet);
    }

    /** The sheet's policy versions, in the order made. */
    @Transactional(readOnly = true)
    public net.officefloor.hq.app.sheet.PolicyVersions policyVersions(String sheet) {
        requireSheet(sheet);
        return sheetService.policyVersions(sheet);
    }

    /** The sheet's today: the date the settings shown are in force on. */
    @Transactional(readOnly = true)
    public LocalDate today(String sheet) {
        return requireSheet(sheet).getToday();
    }

    /** The clerk limit in force on the sheet's today; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheet) {
        requireSheet(sheet);
        return sheetService.clerkLimit(sheet);
    }

    /** Records the clerk limit (null: no limit) from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setClerkLimit(String sheet, String user, BigDecimal limit, LocalDate from) {
        BigDecimal value = limit == null ? null : limit.setScale(2);
        record(sheet, user, DatedSettings.CLERK_LIMIT, value == null ? null : value.toPlainString(), from);
        return value;
    }

    /** Records the grade's own clerk limit (null: none, the sheet's applies) from the date (null: the
     *  sheet's today), writing SETTING_CHANGED with key clerk-limit-<grade>. */
    @Transactional
    public BigDecimal setClerkLimit(String sheet, String user, Grade grade, BigDecimal limit, LocalDate from) {
        BigDecimal value = limit == null ? null : limit.setScale(2);
        record(sheet, user, DatedSettings.clerkLimitKey(grade), value == null ? null : value.toPlainString(), from);
        return value;
    }

    /** Records the floor from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setFloor(String sheet, String user, BigDecimal floor, LocalDate from) {
        BigDecimal value = floor.setScale(2);
        record(sheet, user, DatedSettings.FLOOR, value.toPlainString(), from);
        return value;
    }

    /** Records the cap (null: no cap) from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setCap(String sheet, String user, BigDecimal cap, LocalDate from) {
        BigDecimal value = cap == null ? null : cap.setScale(2);
        record(sheet, user, DatedSettings.CAP, value == null ? null : value.toPlainString(), from);
        return value;
    }

    /** Records the proof threshold (null: none) from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setProofThreshold(String sheet, String user, BigDecimal threshold, LocalDate from) {
        BigDecimal value = threshold == null ? null : threshold.setScale(2);
        record(sheet, user, DatedSettings.PROOF_THRESHOLD, value == null ? null : value.toPlainString(), from);
        return value;
    }

    /** Records the grade's own proof threshold (null: none) from the date (null: the sheet's today),
     *  writing SETTING_CHANGED with key proof-threshold-<grade>. */
    @Transactional
    public BigDecimal setProofThreshold(String sheet, String user, Grade grade, BigDecimal threshold, LocalDate from) {
        BigDecimal value = threshold == null ? null : threshold.setScale(2);
        record(sheet, user, DatedSettings.proofThresholdKey(grade), value == null ? null : value.toPlainString(), from);
        return value;
    }

    /** Records the note threshold (null: none) from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setNoteThreshold(String sheet, String user, BigDecimal threshold, LocalDate from) {
        BigDecimal value = threshold == null ? null : threshold.setScale(2);
        record(sheet, user, DatedSettings.NOTE_THRESHOLD, value == null ? null : value.toPlainString(), from);
        return value;
    }

    /** Records the review threshold (null: none) from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setReviewThreshold(String sheet, String user, BigDecimal threshold, LocalDate from) {
        BigDecimal value = threshold == null ? null : threshold.setScale(2);
        record(sheet, user, DatedSettings.REVIEW_THRESHOLD, value == null ? null : value.toPlainString(), from);
        return value;
    }

    /** Records the rounding mode (null: none, the policy date decides) from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public String setRounding(String sheet, String user, String mode, LocalDate from) {
        record(sheet, user, DatedSettings.ROUNDING, mode, from);
        return mode;
    }

    /** Records the sheet's terms in days from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public int setTerms(String sheet, String user, int terms, LocalDate from) {
        record(sheet, user, DatedSettings.TERMS, Integer.toString(terms), from);
        return terms;
    }

    /** Records the grade's own terms in days from the date, writing SETTING_CHANGED with key terms-<grade>. */
    @Transactional
    public int setTerms(String sheet, String user, Grade grade, int terms, LocalDate from) {
        record(sheet, user, DatedSettings.termsKey(grade), Integer.toString(terms), from);
        return terms;
    }

    /** Records the grade's grace days (null: none) from the date, writing SETTING_CHANGED with key grace-<grade>. */
    @Transactional
    public Integer setGrace(String sheet, String user, Grade grade, Integer days, LocalDate from) {
        record(sheet, user, DatedSettings.graceKey(grade), days == null ? null : days.toString(), from);
        return days;
    }

    /** Records the late percent from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setLatePct(String sheet, String user, BigDecimal latePct, LocalDate from) {
        BigDecimal value = latePct.setScale(2);
        record(sheet, user, DatedSettings.LATE_PCT, value.toPlainString(), from);
        return value;
    }

    /**
     * Records a dated setting's value (null: blank) from the date given, else from the sheet's today,
     * writing SETTING_CHANGED (with from=<date> at its end when a date was given).
     */
    private void record(String sheet, String user, String key, String value, LocalDate from) {
        Sheet s = requireSheet(sheet);
        sheetService.record(sheet, key, from != null ? from : s.getToday(), value);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip() + " key=" + key + " value="
                + (value == null ? "" : value) + (from != null ? " from=" + from : ""));
    }

    /** The sheet's policy date as set; null when blank (the sheet's today is used). */
    @Transactional(readOnly = true)
    public LocalDate policyDate(String sheet) {
        return requireSheet(sheet).getPolicyDate();
    }

    /** Sets the sheet's policy date (null: blank, the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public LocalDate setPolicyDate(String sheet, String user, LocalDate policyDate) {
        Sheet s = requireSheet(sheet);
        s.setPolicyDate(policyDate);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip() + " key=policy-date value="
                + (policyDate == null ? "" : policyDate.toString()));
        return policyDate;
    }

    /** The sheet's grace days; null when blank (off). */
    @Transactional(readOnly = true)
    public Integer graceDays(String sheet) {
        return requireSheet(sheet).getGraceDays();
    }

    /** Sets the sheet's grace days (null: blank, off), writing SETTING_CHANGED. Not dated. */
    @Transactional
    public Integer setGraceDays(String sheet, String user, Integer days) {
        Sheet s = requireSheet(sheet);
        s.setGraceDays(days);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=grace-days value=" + (days == null ? "" : days.toString()));
        return days;
    }

    /** The most OPEN or PENDING claims a person may hold; null when blank (none). */
    @Transactional(readOnly = true)
    public Integer maxOpen(String sheet) {
        return requireSheet(sheet).getMaxOpen();
    }

    /** Sets the most OPEN or PENDING claims a person may hold (null: blank, none), writing SETTING_CHANGED. Not dated. */
    @Transactional
    public Integer setMaxOpen(String sheet, String user, Integer max) {
        Sheet s = requireSheet(sheet);
        s.setMaxOpen(max);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=max-open value=" + (max == null ? "" : max.toString()));
        return max;
    }

    /** The sheet's review SLA in days; null when blank (none). */
    @Transactional(readOnly = true)
    public Integer reviewSla(String sheet) {
        return requireSheet(sheet).getReviewSla();
    }

    /** Sets the sheet's review SLA in days (null: blank, none), writing SETTING_CHANGED. Not dated. */
    @Transactional
    public Integer setReviewSla(String sheet, String user, Integer days) {
        Sheet s = requireSheet(sheet);
        s.setReviewSla(days);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=review-sla value=" + (days == null ? "" : days.toString()));
        return days;
    }

    /** The sheet's pending SLA in days; null when blank (none). */
    @Transactional(readOnly = true)
    public Integer pendingSla(String sheet) {
        return requireSheet(sheet).getPendingSla();
    }

    /** Sets the sheet's pending SLA in days (null: blank, none), writing SETTING_CHANGED. Not dated. */
    @Transactional
    public Integer setPendingSla(String sheet, String user, Integer days) {
        Sheet s = requireSheet(sheet);
        s.setPendingSla(days);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=pending-sla value=" + (days == null ? "" : days.toString()));
        return days;
    }

    /** The sheet's MID score threshold; null when blank. */
    @Transactional(readOnly = true)
    public Integer scoreMid(String sheet) {
        return requireSheet(sheet).getScoreMid();
    }

    /** Sets the sheet's MID score threshold (null: blank), writing SETTING_CHANGED. Not dated. */
    @Transactional
    public Integer setScoreMid(String sheet, String user, Integer value) {
        Sheet s = requireSheet(sheet);
        s.setScoreMid(value);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=score-mid value=" + (value == null ? "" : value.toString()));
        return value;
    }

    /** The sheet's HIGH score threshold; null when blank. */
    @Transactional(readOnly = true)
    public Integer scoreHigh(String sheet) {
        return requireSheet(sheet).getScoreHigh();
    }

    /** Sets the sheet's HIGH score threshold (null: blank), writing SETTING_CHANGED. Not dated. */
    @Transactional
    public Integer setScoreHigh(String sheet, String user, Integer value) {
        Sheet s = requireSheet(sheet);
        s.setScoreHigh(value);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=score-high value=" + (value == null ? "" : value.toString()));
        return value;
    }

    /** Whether the sheet's score log is on. */
    @Transactional(readOnly = true)
    public boolean scoreLog(String sheet) {
        return requireSheet(sheet).isScoreLog();
    }

    /** Sets the sheet's score log switch (false: blank, off), writing SETTING_CHANGED. Not dated. */
    @Transactional
    public boolean setScoreLog(String sheet, String user, boolean on) {
        Sheet s = requireSheet(sheet);
        s.setScoreLog(on);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=score-log value=" + (on ? "on" : ""));
        return on;
    }

    /** The sheet's escalation gap in days; null when blank (off). */
    @Transactional(readOnly = true)
    public Integer escalateAfter(String sheet) {
        return requireSheet(sheet).getEscalateAfter();
    }

    /** Sets the sheet's escalation gap in days (null: blank, off), writing SETTING_CHANGED. Not dated. */
    @Transactional
    public Integer setEscalateAfter(String sheet, String user, Integer days) {
        Sheet s = requireSheet(sheet);
        s.setEscalateAfter(days);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=escalate-after value=" + (days == null ? "" : days.toString()));
        return days;
    }

    /** The month (1 to 12) the sheet's fiscal year starts in. */
    @Transactional(readOnly = true)
    public int fiscalStartMonth(String sheet) {
        return requireSheet(sheet).getFiscalStartMonth();
    }

    /** Sets the month (1 to 12) the sheet's fiscal year starts in, writing SETTING_CHANGED. Not dated. */
    @Transactional
    public int setFiscalStartMonth(String sheet, String user, int month) {
        Sheet s = requireSheet(sheet);
        s.setFiscalStartMonth(month);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=fiscal-start-month value=" + month);
        return month;
    }

    /** The sheet's pot; null when blank (none). */
    @Transactional(readOnly = true)
    public java.math.BigDecimal pot(String sheet) {
        return requireSheet(sheet).getPot();
    }

    /** Sets the sheet's pot (null: blank, none), writing SETTING_CHANGED. Not dated. */
    @Transactional
    public java.math.BigDecimal setPot(String sheet, String user, java.math.BigDecimal pot) {
        Sheet s = requireSheet(sheet);
        s.setPot(pot);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=pot value=" + (pot == null ? "" : pot.toPlainString()));
        return pot;
    }

    /** The sheet's alert threshold; null when blank (off). */
    @Transactional(readOnly = true)
    public java.math.BigDecimal alertThreshold(String sheet) {
        return requireSheet(sheet).getAlertThreshold();
    }

    /** Sets the sheet's alert threshold (null: blank, off), writing SETTING_CHANGED. Not dated. */
    @Transactional
    public java.math.BigDecimal setAlertThreshold(String sheet, String user, java.math.BigDecimal threshold) {
        Sheet s = requireSheet(sheet);
        s.setAlertThreshold(threshold);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=alert-threshold value=" + (threshold == null ? "" : threshold.toPlainString()));
        return threshold;
    }

    /** The sheet's proof kinds, a comma separated list; null when blank (none). */
    @Transactional(readOnly = true)
    public String proofKinds(String sheet) {
        return requireSheet(sheet).getProofKinds();
    }

    /** Sets the sheet's proof kinds (null: blank, none), writing SETTING_CHANGED. Not dated. */
    @Transactional
    public String setProofKinds(String sheet, String user, String kinds) {
        Sheet s = requireSheet(sheet);
        s.setProofKinds(kinds);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=proof-kinds value=" + (kinds == null ? "" : kinds));
        return kinds;
    }

    /** The sheet's default grade; null when blank (A). */
    @Transactional(readOnly = true)
    public String defaultGrade(String sheet) {
        return requireSheet(sheet).getDefaultGrade();
    }

    /** Sets the sheet's default grade (null: blank, A), writing SETTING_CHANGED. Not dated; changes no one. */
    @Transactional
    public String setDefaultGrade(String sheet, String user, String grade) {
        Sheet s = requireSheet(sheet);
        s.setDefaultGrade(grade);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=default-grade value=" + (grade == null ? "" : grade));
        return grade;
    }

    /** The sheet's parent sheet id; null when blank (none). */
    @Transactional(readOnly = true)
    public String parent(String sheet) {
        return requireSheet(sheet).getParentId();
    }

    /**
     * Sets the sheet's parent sheet (null: blank, none), writing SETTING_CHANGED. Not dated. Refused
     * when it is the sheet itself, a sheet that has this sheet as an ancestor, or a sheet never loaded.
     */
    @Transactional
    public String setParent(String sheet, String user, String parent) {
        Sheet s = requireSheet(sheet);
        if (parent != null) {
            if (parent.equals(sheet)) {
                throw new ParentRefusedException("A sheet cannot be its own parent");
            }
            Sheet p = sheets.findById(parent)
                    .orElseThrow(() -> new ParentRefusedException("No such sheet: " + parent));
            Set<String> seen = new LinkedHashSet<>();
            for (String up = p.getParentId(); up != null && seen.add(up);
                    up = sheets.findById(up).map(Sheet::getParentId).orElse(null)) {
                if (up.equals(sheet)) {
                    throw new ParentRefusedException("Sheet " + parent + " has this sheet as an ancestor");
                }
            }
        }
        s.setParentId(parent);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=parent value=" + (parent == null ? "" : parent));
        return parent;
    }

    /** The sheet's entry date; null when blank (off). */
    @Transactional(readOnly = true)
    public LocalDate entryDate(String sheet) {
        return requireSheet(sheet).getEntryDate();
    }

    /** Sets the sheet's entry date (null: blank, off), writing SETTING_CHANGED. Not dated. */
    @Transactional
    public LocalDate setEntryDate(String sheet, String user, LocalDate date) {
        Sheet s = requireSheet(sheet);
        s.setEntryDate(date);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=entry-date value=" + (date == null ? "" : date.toString()));
        return date;
    }

    /** The sheet's period numbering from-date; null when blank (off). */
    @Transactional(readOnly = true)
    public LocalDate periodNumberingFrom(String sheet) {
        return requireSheet(sheet).getPeriodNumberingFrom();
    }

    /** Sets the sheet's period numbering from-date (null: blank, off), writing SETTING_CHANGED. */
    @Transactional
    public LocalDate setPeriodNumberingFrom(String sheet, String user, LocalDate from) {
        Sheet s = requireSheet(sheet);
        s.setPeriodNumberingFrom(from);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=period-numbering-from value=" + (from == null ? "" : from.toString()));
        return from;
    }

    /**
     * Whether the user may settle a claim of the due outright: a clerk may not when it is above the
     * clerk limit in force on the claim's date for the person's grade (its own when set, else the sheet's; the claim
     * then goes PENDING for a steward). A steward settles anything; an unknown due (n/a) is within
     * any limit.
     */
    @Transactional(readOnly = true)
    public boolean maySettle(String sheet, String user, Grade grade, LocalDate claimDate, BigDecimal due) {
        requireSheet(sheet);
        BigDecimal limit = sheetService.clerkLimit(sheet, grade, claimDate);
        if (limit == null || due == null || due.compareTo(limit) <= 0) {
            return true;
        }
        return roleOf(sheet, user) == Role.steward;
    }

    /**
     * The sheet's permission matrix as entered, by action key (open, settle, void, reassign, close,
     * reopen): the comma separated roles, blank for the standing rule.
     */
    @Transactional(readOnly = true)
    public Map<String, String> permissions(String sheet) {
        requireSheet(sheet);
        Map<String, String> byKey = new LinkedHashMap<>();
        for (Action a : Action.values()) {
            byKey.put(a.key(), "");
        }
        for (SheetPermission p : permissions.findBySheetId(sheet)) {
            byKey.put(p.getAction(), p.getRoles() == null ? "" : p.getRoles());
        }
        return byKey;
    }

    /**
     * Records which roles may take the action (blank: the standing rule), writing SETTING_CHANGED
     * key=perm-<action>. The roles are a comma separated list of clerk and steward; anything else is
     * refused. Returns the list as recorded.
     */
    @Transactional
    public String setPermission(String sheet, String user, Action action, String roles) {
        requireSheet(sheet);
        String value = normalRoles(roles);
        SheetPermission p = permissions.findBySheetIdAndAction(sheet, action.key()).orElse(null);
        if (p == null) {
            permissions.saveAndFlush(new SheetPermission(sheet, action.key(), value.isEmpty() ? null : value));
        } else {
            p.setRoles(value.isEmpty() ? null : value);
            permissions.flush();
        }
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip() + " key=perm-" + action.key()
                + " value=" + value);
        return value;
    }

    /** The roles as entered, trimmed and without repeats; refused when one is not a role. */
    private static String normalRoles(String roles) {
        Set<String> seen = new LinkedHashSet<>();
        String all = roles == null ? "" : roles.strip();
        if (all.isEmpty()) {
            return "";
        }
        for (String r : all.split(",")) {
            String role = r.strip();
            try {
                if (Role.valueOf(role) == Role.viewer) {
                    throw new PermissionRefusedException("A viewer may take no action");
                }
            } catch (IllegalArgumentException e) {
                throw new PermissionRefusedException("Not a role: " + role);
            }
            seen.add(role);
        }
        return String.join(",", seen);
    }

    /** Whether the user's role may take the action on the sheet: by its entry, else its standing rule. A viewer may take none. */
    @Transactional(readOnly = true)
    public boolean may(String sheet, String user, Action action) {
        Role role = roleOf(sheet, user);
        if (role == Role.viewer) {
            return false;
        }
        if (role == Role.restricted) {
            role = Role.clerk; // a restricted user acts as a clerk in every rule
        }
        String roles = permissions.findBySheetIdAndAction(sheet, action.key()).map(SheetPermission::getRoles)
                .orElse(null);
        if (roles == null || roles.isBlank()) {
            return action.standing().contains(role);
        }
        for (String r : roles.split(",")) {
            if (r.strip().equals(role.name())) {
                return true;
            }
        }
        return false;
    }

    /** Whether the user is a viewer on the sheet: one who sees everything and may change nothing. */
    @Transactional(readOnly = true)
    public boolean isViewer(String sheet, String user) {
        return user != null && roleOf(sheet, user) == Role.viewer;
    }

    /** Refuses the change when the user is a viewer on the sheet. */
    @Transactional(readOnly = true)
    public void requireMayChange(String sheet, String user) {
        if (isViewer(sheet, user)) {
            throw new ViewerRefusedException(sheet, user.strip());
        }
    }

    /** Archives the sheet, writing SHEET_ARCHIVED. Refused unless the user is a steward. */
    @Transactional
    public Sheet archive(String sheet, String user) {
        requireSheet(sheet);
        String by = user.strip();
        if (!isSteward(sheet, by)) {
            throw new ArchiveRefusedException("Only a steward may archive the sheet");
        }
        Sheet s = sheetService.archive(sheet);
        audit.recordOnCommit("SHEET_ARCHIVED sheet=" + sheet + " by=" + by);
        return s;
    }

    /** Whether the user is a steward on the sheet. */
    @Transactional(readOnly = true)
    public boolean isSteward(String sheet, String user) {
        return roleOf(sheet, user) == Role.steward;
    }

    private Sheet requireSheet(String sheet) {
        return sheets.findById(sheet).orElseThrow(() -> new SheetNotFoundException(sheet));
    }
}
