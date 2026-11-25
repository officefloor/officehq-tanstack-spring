package net.officefloor.hq.app.sheet;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** A sheet: the unit everything else in the app is kept under, identified by a typed id. */
@Entity
@Table(name = "sheet")
@jakarta.persistence.SecondaryTable(name = "sheet_parent",
        pkJoinColumns = @jakarta.persistence.PrimaryKeyJoinColumn(name = "sheet_ref"))
@org.hibernate.annotations.SecondaryRow(table = "sheet_parent", optional = true)
public class Sheet {

    @Id
    private String id;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's own "today": every date decision and default date on this sheet uses it. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The last claim number given out on this sheet (0 before the first claim is opened). */
    @Column(name = "last_claim_number", nullable = false, insertable = false, updatable = false)
    private long lastClaimNumber;

    /** The dated values of the settings that carry a figure (see {@link SheetSetting}): the floor,
     *  the late percent, the terms (the sheet's and each grade's), the clerk limit and the cap. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "sheet_setting", joinColumns = @JoinColumn(name = "sheet_id"))
    private java.util.List<SheetSetting> settings = new java.util.ArrayList<>();

    /** Every change of the settings, in the order made (see {@link #asOf}). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "sheet_setting_log", joinColumns = @JoinColumn(name = "sheet_id"))
    @jakarta.persistence.OrderColumn(name = "seq")
    private java.util.List<SheetSettingChange> settingLog = new java.util.ArrayList<>();

    public static final String FLOOR = "floor";
    public static final String LATE_PCT = "late-pct";
    public static final String TERMS = "terms";
    public static final String CLERK_LIMIT = "clerk-limit";
    public static final String CAP = "cap";
    public static final String PROOF_THRESHOLD = "proof-threshold";
    public static final String PROOF_KINDS = "proof-kinds";
    /** The default grade (not dated): the grade a quick-added person, or an imported line with a
     *  blank grade, is given; blank means A. */
    public static final String DEFAULT_GRADE = "default-grade";
    /** The grades a person may have. */
    public static final java.util.List<String> GRADES = java.util.List.of("A", "B", "C");

    /** The kinds a proof may be. */
    public static final java.util.List<String> PROOF_KIND_VALUES = java.util.List.of("receipt", "photo");
    public static final String NOTE_THRESHOLD = "note-threshold";
    public static final String REVIEW_THRESHOLD = "review-threshold";
    public static final String GRACE_DAYS = "grace-days";
    public static final String ESCALATE_AFTER = "escalate-after";
    /** The maximum of OPEN or PENDING claims per person (not dated): a whole number; blank means none. */
    public static final String MAX_OPEN = "max-open";
    public static final String REVIEW_SLA = "review-sla";
    /** The pending SLA (not dated): whole days; blank means none. */
    public static final String PENDING_SLA = "pending-sla";
    /** The score thresholds (not dated): whole numbers; while both are set each person shows a band. */
    public static final String SCORE_MID = "score-mid";
    public static final String SCORE_HIGH = "score-high";
    /** The score log switch (not dated): "on" or blank. While on, changing the sheet's today writes a
     *  SCORE line per person before the SNAPSHOT lines. */
    public static final String SCORE_LOG = "score-log";
    public static final String POT = "pot";
    public static final String ALERT_THRESHOLD = "alert-threshold";
    public static final String PARENT = "parent";
    public static final String FISCAL_START_MONTH = "fiscal-start-month";
    /** The rounding mode (dated): half-up or half-even; a blank value: none from that date. */
    public static final String ROUNDING = "rounding";
    public static final String HALF_UP = "half-up";
    public static final String HALF_EVEN = "half-even";

    /** The fiscal year start month when none is set: January. */
    public static final int DEFAULT_FISCAL_START_MONTH = 1;

    /** The actions the permission matrix covers. */
    public static final java.util.List<String> PERM_ACTIONS = java.util.List.of("open", "settle", "void", "reassign", "close", "reopen", "today");

    /** The from-date an undated setting is kept under: it applies from the beginning of time. */
    public static final LocalDate UNDATED = LocalDate.of(1, 1, 1);

    /** The key of an action's entry in the permission matrix. */
    public static String permKey(String action) {
        return "perm-" + action;
    }

    /** The roles an action is by when its entry in the permission matrix is blank. */
    public static String standingRoles(String action) {
        if (action.equals("today")) {
            // Changing the sheet's today: anyone but a viewer.
            return "clerk,steward,restricted";
        }
        return action.equals("reassign") || action.equals("reopen") ? "steward" : "clerk,steward";
    }

    /** The action's entry in the permission matrix as written: a comma separated list of roles;
     *  blank ("") keeps the standing rule. */
    public String permission(String action) {
        // Undated: the entry recorded last is the one in force, whatever from-date it is kept under.
        java.util.List<SheetSetting> recorded = history(permKey(action));
        return recorded.isEmpty() ? "" : recorded.get(recorded.size() - 1).getValue();
    }

    /** The proof kinds as written: a comma separated list of kinds; "" when none. Undated: the value
     *  recorded last is in force. */
    public String getProofKindsValue() {
        java.util.List<SheetSetting> recorded = history(PROOF_KINDS);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? "" : v;
    }

    /** The default grade as written: one of the grades; "" when blank. Undated: the value recorded
     *  last is in force. */
    public String getDefaultGradeValue() {
        java.util.List<SheetSetting> recorded = history(DEFAULT_GRADE);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? "" : v;
    }

    /** The grade a new person takes when none is given: the default grade, or A when it is blank. */
    public String getDefaultGrade() {
        String v = getDefaultGradeValue();
        return v.isBlank() ? "A" : v;
    }

    /** The proof kinds: a claim above the proof threshold needs a proof of each before it is settled
     *  or approved; empty when none are set. */
    public java.util.List<String> getProofKinds() {
        String v = getProofKindsValue();
        return v.isBlank() ? java.util.List.of()
                : java.util.Arrays.stream(v.split(",")).map(String::trim).filter(k -> !k.isEmpty()).distinct().toList();
    }

    /** Whether the role may take the action: it is in the action's entry, or (blank) in the standing rule. */
    public boolean allows(String action, String role) {
        String entry = permission(action);
        String roles = entry == null || entry.isBlank() ? standingRoles(action) : entry;
        return java.util.Arrays.stream(roles.split(",")).map(String::trim).anyMatch(r -> r.equals(role));
    }

    /** The grace days: once the sheet's today moves past an open period's to-date plus these
     *  many days, the period is closed; null: off. Undated: the value recorded last is in force. */
    public Integer getGraceDays() {
        java.util.List<SheetSetting> recorded = history(GRACE_DAYS);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? null : Integer.valueOf(v);
    }

    /** The escalation gap: reminding a claim whose previous reminder was at least these many days
     *  before the sheet's today escalates it; null: off. Undated: the value recorded last is in force. */
    public Integer getEscalateAfter() {
        java.util.List<SheetSetting> recorded = history(ESCALATE_AFTER);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? null : Integer.valueOf(v);
    }

    /** The maximum of OPEN or PENDING claims per person; null: none. Undated: the value recorded last is in force. */
    public Integer getMaxOpen() {
        java.util.List<SheetSetting> recorded = history(MAX_OPEN);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? null : Integer.valueOf(v);
    }

    /** The mid score threshold; null: blank. Undated: the value recorded last is in force. */
    public Integer getScoreMid() {
        java.util.List<SheetSetting> recorded = history(SCORE_MID);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? null : Integer.valueOf(v);
    }

    /** The score log switch as written: "on" or "" (blank). Undated: the value recorded last is in force. */
    public String getScoreLogValue() {
        java.util.List<SheetSetting> recorded = history(SCORE_LOG);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? "" : v;
    }

    /** Whether the score log is on. */
    public boolean isScoreLog() {
        return "on".equals(getScoreLogValue());
    }

    /** The high score threshold; null: blank. Undated: the value recorded last is in force. */
    public Integer getScoreHigh() {
        java.util.List<SheetSetting> recorded = history(SCORE_HIGH);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? null : Integer.valueOf(v);
    }

    /** The review SLA: a REVIEW claim whose review day plus these many days is before the sheet's
     *  today is late; null: none. Undated: the value recorded last is in force. */
    public Integer getReviewSla() {
        java.util.List<SheetSetting> recorded = history(REVIEW_SLA);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? null : Integer.valueOf(v);
    }

    /** The pending SLA: a PENDING claim whose pending day plus these many days is before the sheet's
     *  today is late; null: none. Undated: the value recorded last is in force. */
    public Integer getPendingSla() {
        java.util.List<SheetSetting> recorded = history(PENDING_SLA);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? null : Integer.valueOf(v);
    }

    /** The grades the sheet's settings name: A, B and C, then any other grade with a setting of its
     *  own (its terms, grace days, clerk limit or proof threshold), in code order. */
    public java.util.List<String> settingGrades() {
        java.util.Set<String> more = new java.util.TreeSet<>();
        for (SheetSetting setting : settings) {
            for (String prefix : java.util.List.of(gradeTermsKey(""), gradeGraceKey(""), gradeClerkLimitKey(""),
                    gradeProofThresholdKey(""))) {
                String key = setting.getKey();
                if (key.startsWith(prefix) && key.substring(prefix.length()).matches("[A-Z]{1,3}")) {
                    more.add(key.substring(prefix.length()));
                }
            }
        }
        java.util.List<String> all = new java.util.ArrayList<>(GRADES);
        more.stream().filter(g -> !all.contains(g)).forEach(all::add);
        return all;
    }

    /** The key of a grade's own terms. */
    public static String gradeTermsKey(String grade) {
        return TERMS + "-" + grade;
    }

    /** The key of a grade's grace days (dated; a blank value: none). */
    public static String gradeGraceKey(String grade) {
        return "grace-" + grade;
    }

    /** A grade's grace days in force on the date; null when it has none then (none recorded, or blank). */
    public Integer gradeGraceOn(String grade, LocalDate date) {
        return grade == null ? null
                : inForce(gradeGraceKey(grade), date).map(SheetSetting::getValue).map(Integer::valueOf).orElse(null);
    }

    /** The date a claim of {@code claimDate} due by {@code dueBy}, for a person whose grade in force on
     *  the claim's date is {@code grade}, is late from: its due-by plus the grade's grace days in force
     *  on the claim's date (none: its due-by). It is overdue once this is before today, and its late
     *  charge's 30-day boundaries are counted from it. */
    public LocalDate lateFrom(String grade, LocalDate claimDate, LocalDate dueBy) {
        if (dueBy == null) {
            return null;
        }
        Integer grace = claimDate == null ? null : gradeGraceOn(grade, claimDate);
        return grace == null ? dueBy : dueBy.plusDays(grace);
    }

    public static final BigDecimal DEFAULT_FLOOR = new BigDecimal("1.00");

    public static final int DEFAULT_TERMS = 14;

    public static final BigDecimal DEFAULT_LATE_PCT = new BigDecimal("0.00");

    /** The rounding policy date: a claim dated before it rounds half up, one dated on or after it
     *  half to even; null: the sheet's today. */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** Period numbering from: while the sheet's today is on or after it, a claim opened is numbered
     *  within its period; null: off. */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** The entry date: while set, the default date of a new claim in place of the sheet's today;
     *  null: off. */
    @Column(name = "entry_date")
    private LocalDate entryDate;

    /** Whether the sheet is archived: everything on it stays visible and every change is refused. */
    @Column(name = "archived", nullable = false)
    private boolean archived;

    /** How many days make one late period. */
    public static final int LATE_PERIOD_DAYS = 30;

    /** The number of the sheet's last settle batch (0 before the first): a bulk settle that settles
     *  at least one claim takes the next. */
    @Column(name = "last_settle_batch", nullable = false)
    private long lastSettleBatch;

    /** The parent sheet's id; null: none. Kept apart from the sheet's own row (in {@code sheet_parent},
     *  which references no sheet) so it is not part of the sheet's history: the as-of view shows it too. */
    @Column(name = "parent_ref", table = "sheet_parent")
    private String parent;

    protected Sheet() {}

    public Sheet(String id, String createdBy, Instant createdAt, LocalDate today) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.today = today;
    }

    public String getId() { return id; }

    public String getCreatedBy() { return createdBy; }

    public Instant getCreatedAt() { return createdAt; }

    public LocalDate getToday() { return today; }

    public void setToday(LocalDate today) { this.today = today; }

    public boolean isArchived() { return archived; }

    public void archive() { this.archived = true; }

    /** Records a setting's value from a date (null value: none), replacing the value it had
     *  recorded for that date. */
    public void record(String key, LocalDate from, String value) {
        settings.removeIf(v -> v.getKey().equals(key) && v.getFromDate().equals(from));
        settings.add(new SheetSetting(key, from, value));
        settingLog.add(new SheetSettingChange(key, from, value, false, today));
    }

    /** Drops every value recorded for the setting (an undated setting keeps only its latest). */
    public void forget(String key) {
        settings.removeIf(v -> v.getKey().equals(key));
        settingLog.add(new SheetSettingChange(key, null, null, true, today));
    }

    /**
     * The sheet as it stood at the end of the date, with that date standing in for its today: its
     * settings rebuilt from the changes made while its today was on or before the date. A detached
     * copy, never saved.
     */
    public Sheet asOf(LocalDate date) {
        Sheet copy = new Sheet(id, createdBy, createdAt, date);
        copy.policyDate = policyDate;
        copy.periodNumberingFrom = periodNumberingFrom;
        copy.entryDate = entryDate;
        copy.archived = archived;
        copy.parent = parent;
        copy.lastClaimNumber = lastClaimNumber;
        copy.lastSettleBatch = lastSettleBatch;
        for (SheetSettingChange c : settingLog) {
            if (!c.getRecordedOn().isAfter(date)) {
                copy.settingLog.add(c);
            }
        }
        if (settingLog.isEmpty()) {
            // Settings recorded before changes were kept count on every date.
            copy.settings = new java.util.ArrayList<>(settings);
            return copy;
        }
        for (SheetSettingChange c : settingLog) {
            if (c.getRecordedOn().isAfter(date)) {
                continue;
            }
            if (c.isForgotten()) {
                copy.settings.removeIf(v -> v.getKey().equals(c.getKey()));
            } else {
                copy.settings.removeIf(v -> v.getKey().equals(c.getKey()) && v.getFromDate().equals(c.getFromDate()));
                copy.settings.add(new SheetSetting(c.getKey(), c.getFromDate(), c.getValue()));
            }
        }
        return copy;
    }

    /** The settings versioned together as the policy: every change of one of them is a new policy version. */
    public static final java.util.Set<String> POLICY_KEYS = java.util.Set.of(ROUNDING, FLOOR, CAP, TERMS, LATE_PCT, CLERK_LIMIT);

    /** The policy versions, numbered from 1 in the order made: each one's from-date (null: none, it
     *  counts on every date). */
    public java.util.List<LocalDate> policyVersions() {
        java.util.List<LocalDate> versions = new java.util.ArrayList<>();
        for (SheetSettingChange c : settingLog) {
            if (!c.isForgotten() && POLICY_KEYS.contains(c.getKey())) {
                versions.add(c.getFromDate() == null || c.getFromDate().equals(UNDATED) ? null : c.getFromDate());
            }
        }
        return versions;
    }

    /** The policy version changes, in the order made: version n is the n-th. */
    public java.util.List<SheetSettingChange> policyChanges() {
        return settingLog.stream().filter(c -> !c.isForgotten() && POLICY_KEYS.contains(c.getKey())).toList();
    }

    /** The current policy version: how many have been made (0: none). */
    public int policyVersion() { return policyVersions().size(); }

    /** The policy version in force on the date: the number of versions whose from-date is on or
     *  before it (a version with no from-date counts always). */
    public int policyVersionOn(LocalDate date) {
        return (int) policyVersions().stream().filter(f -> f == null || (date != null && !f.isAfter(date))).count();
    }

    /** The value of the setting in force on the date: the one with the latest from-date on or before it. */
    public java.util.Optional<SheetSetting> inForce(String key, LocalDate date) {
        SheetSetting best = null;
        for (SheetSetting v : settings) {
            if (v.getKey().equals(key) && !v.getFromDate().isAfter(date)
                    && (best == null || v.getFromDate().isAfter(best.getFromDate()))) {
                best = v;
            }
        }
        return java.util.Optional.ofNullable(best);
    }

    /** The values recorded for a setting, by from-date (earliest first). */
    public java.util.List<SheetSetting> history(String key) {
        return settings.stream().filter(v -> v.getKey().equals(key))
                .sorted(java.util.Comparator.comparing(SheetSetting::getFromDate)).toList();
    }

    private BigDecimal amountOn(String key, LocalDate date, BigDecimal start) {
        return inForce(key, date).map(v -> v.getValue() == null ? null : new BigDecimal(v.getValue())).orElse(start);
    }

    /** The clerk limit in force on the sheet's today: the highest due a clerk may settle (two
     *  decimals); null when there is no limit. */
    public BigDecimal getClerkLimit() { return clerkLimitOn(today); }

    /** The clerk limit in force on the date; null when there is no limit then. */
    public BigDecimal clerkLimitOn(LocalDate date) { return amountOn(CLERK_LIMIT, date, null); }

    /** The key of a grade's own clerk limit (dated; a blank value: none). */
    public static String gradeClerkLimitKey(String grade) {
        return CLERK_LIMIT + "-" + grade;
    }

    /** A grade's own clerk limit in force on the sheet's today; null when it has none then. */
    public BigDecimal gradeClerkLimit(String grade) {
        return gradeClerkLimitOn(grade, today);
    }

    /** A grade's own clerk limit in force on the date; null when it has none then. */
    public BigDecimal gradeClerkLimitOn(String grade, LocalDate date) {
        return grade == null ? null : amountOn(gradeClerkLimitKey(grade), date, null);
    }

    /** The clerk limit for a claim whose person's grade is {@code grade}: the grade's own in force on
     *  the sheet's today when it has one, else the sheet's. */
    public BigDecimal clerkLimitFor(String grade) {
        return clerkLimitFor(grade, today);
    }

    /** The clerk limit for a claim of the date whose person's grade is {@code grade}: the grade's own
     *  in force on the date when it has one, else the sheet's in force on the date. */
    public BigDecimal clerkLimitFor(String grade, LocalDate date) {
        LocalDate on = date != null ? date : today;
        BigDecimal own = gradeClerkLimitOn(grade, on);
        return own != null ? own : clerkLimitOn(on);
    }

    /** The floor in force on the date: a live due of a claim of that date is at least it. */
    public BigDecimal floorOn(LocalDate date) { return amountOn(FLOOR, date, DEFAULT_FLOOR); }

    /** The cap in force on the sheet's today: a person's due-total is at most it; null: no cap. */
    public BigDecimal getCap() { return capOn(today); }

    /** The cap in force on the date; null: no cap then. */
    public BigDecimal capOn(LocalDate date) { return amountOn(CAP, date, null); }

    /** The pot (not dated): what a balanced pool splits among its members by share; null: none. */
    public BigDecimal getPot() {
        java.util.List<SheetSetting> recorded = history(POT);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? null : new BigDecimal(v);
    }

    /** The alert threshold (not dated): a person whose due-total crosses above it is alerted; null: off. */
    public BigDecimal getAlertThreshold() {
        java.util.List<SheetSetting> recorded = history(ALERT_THRESHOLD);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? null : new BigDecimal(v);
    }

    /** The fiscal year start month (not dated), 1 to 12: a fiscal year runs twelve months from the
     *  first day of this month. 1 (January) unless set. */
    public int getFiscalStartMonth() {
        java.util.List<SheetSetting> recorded = history(FISCAL_START_MONTH);
        String v = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1).getValue();
        return v == null ? DEFAULT_FISCAL_START_MONTH : Integer.parseInt(v);
    }

    /** The calendar year of the first day of the fiscal year the date falls in, for a fiscal year
     *  starting on the first of {@code startMonth}: the fiscal year is named FY followed by it. */
    public static int fiscalYearOf(LocalDate date, int startMonth) {
        return date.getMonthValue() >= startMonth ? date.getYear() : date.getYear() - 1;
    }

    /** The name of the fiscal year the date falls in on this sheet: FY and the calendar year its first day falls in. */
    public String fiscalYearName(LocalDate date) {
        return String.format("FY%04d", fiscalYearOf(date, getFiscalStartMonth()));
    }

    /** The parent sheet's id (not dated): a grade with no rate in force on a date here takes the
     *  parent's, then its parent's, up to three levels up; null: none. */
    public String getParent() { return parent; }

    public void setParent(String parent) { this.parent = parent == null || parent.isBlank() ? null : parent; }

    /** The proof threshold in force on the date: a claim of that date whose due is above it needs a
     *  proof before it is settled or approved; null: none. */
    public BigDecimal proofThresholdOn(LocalDate date) { return amountOn(PROOF_THRESHOLD, date, null); }

    /** The key of a grade's own proof threshold (dated; a blank value: none). */
    public static String gradeProofThresholdKey(String grade) {
        return PROOF_THRESHOLD + "-" + grade;
    }

    /** A grade's own proof threshold in force on the date; null when it has none then (none recorded, or blank). */
    public BigDecimal gradeProofThresholdOn(String grade, LocalDate date) {
        return grade == null ? null : amountOn(gradeProofThresholdKey(grade), date, null);
    }

    /** The proof threshold for a claim of the date whose person's grade on it is {@code grade}: the
     *  grade's own in force on the date when it has one, else the sheet's. */
    public BigDecimal proofThresholdFor(String grade, LocalDate date) {
        BigDecimal own = gradeProofThresholdOn(grade, date);
        return own != null ? own : proofThresholdOn(date);
    }

    /** The note threshold in force on the date: a claim of that date whose due is above it cannot be
     *  opened with an empty note; null: none. */
    public BigDecimal noteThresholdOn(LocalDate date) { return amountOn(NOTE_THRESHOLD, date, null); }

    /** The review threshold in force on the date: a claim of that date whose due is above it goes to
     *  REVIEW when opened, until a steward reviews it; null: none. */
    public BigDecimal reviewThresholdOn(LocalDate date) { return amountOn(REVIEW_THRESHOLD, date, null); }

    /** A person's due-total as it counts: the cap covers the due-total plus the person's cut total,
     *  so the due-total is at most the cap less the cut total, not below 0.00 (null stays null: n/a is
     *  not capped; a null cut total is 0.00). */
    public BigDecimal capped(BigDecimal dueTotal, BigDecimal cutTotal) {
        return capped(dueTotal, cutTotal, null);
    }

    /** As {@link #capped(BigDecimal, BigDecimal)}, by the cap in force on {@code capDate}: the date of
     *  the person's latest claim that counts (null: none, the sheet's today). */
    public BigDecimal capped(BigDecimal dueTotal, BigDecimal cutTotal, LocalDate capDate) {
        BigDecimal cap = capOn(capDate != null ? capDate : today);
        if (dueTotal == null || cap == null) {
            return dueTotal;
        }
        BigDecimal room = cap.subtract(cutTotal == null ? BigDecimal.ZERO : cutTotal).max(BigDecimal.ZERO).setScale(2);
        return dueTotal.compareTo(room) <= 0 ? dueTotal : room;
    }

    /** The sheet's terms in force on the date. */
    public int termsOn(LocalDate date) {
        return inForce(TERMS, date).map(v -> Integer.parseInt(v.getValue())).orElse(DEFAULT_TERMS);
    }

    /** A grade's own terms in force on the date; null when it has none then. */
    public Integer gradeTermsOn(String grade, LocalDate date) {
        return grade == null ? null
                : inForce(gradeTermsKey(grade), date).map(v -> Integer.valueOf(v.getValue())).orElse(null);
    }

    /** The terms for a grade on the date: its own in force then when it has them, else the sheet's. */
    public int termsFor(String grade, LocalDate date) {
        Integer own = gradeTermsOn(grade, date);
        return own != null ? own : termsOn(date);
    }

    /** The late percent in force on the date. */
    public BigDecimal latePctOn(LocalDate date) { return amountOn(LATE_PCT, date, DEFAULT_LATE_PCT); }

    public LocalDate getPolicyDate() { return policyDate; }

    public void setPolicyDate(LocalDate policyDate) { this.policyDate = policyDate; }

    public LocalDate getPeriodNumberingFrom() { return periodNumberingFrom; }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) { this.periodNumberingFrom = periodNumberingFrom; }

    public LocalDate getEntryDate() { return entryDate; }

    public void setEntryDate(LocalDate entryDate) { this.entryDate = entryDate; }

    /** The date a claim takes when none is given: the entry date while set, else the sheet's today. */
    public LocalDate defaultClaimDate() { return entryDate != null ? entryDate : today; }

    /** The rounding mode in force on the date (half-up or half-even); null: none, the policy date rules. */
    public String roundingOn(LocalDate date) {
        return inForce(ROUNDING, date).map(SheetSetting::getValue).filter(v -> !v.isBlank()).orElse(null);
    }

    /** How a claim whose rounding date (its own date, or for a correction the date of the claim it
     *  corrects) is {@code date} rounds: half up before the policy date (blank: the sheet's today),
     *  half to even on or after it; unless a rounding mode is in force on the date, which rules. */
    public java.math.RoundingMode roundingFor(LocalDate date) {
        String mode = roundingOn(date);
        if (HALF_UP.equals(mode)) {
            return java.math.RoundingMode.HALF_UP;
        }
        if (HALF_EVEN.equals(mode)) {
            return java.math.RoundingMode.HALF_EVEN;
        }
        LocalDate policy = policyDate != null ? policyDate : today;
        return date.isBefore(policy) ? java.math.RoundingMode.HALF_UP : java.math.RoundingMode.HALF_EVEN;
    }

    /** Whether a claim whose due-by is {@code dueBy} is overdue on this sheet's today, given it is
     *  OPEN: its due-by is before today. */
    public boolean isOverdue(LocalDate dueBy) {
        return dueBy.isBefore(today);
    }

    /** The late charge on an OPEN claim dated {@code claimDate} due by {@code dueBy} whose figure is
     *  {@code figure}: for every full 30 days past its due-by up to today, the late percent in force on
     *  that boundary date (the due-by plus 30, 60, 90 ... days) of the figure plus the charges of the
     *  boundaries before it (compounding), each rounded like a due
     *  (by {@code rounding}, two decimals), added up; a boundary whose percent is 0.00 adds nothing.
     *  Zero when not overdue a full period; null when the figure is n/a. */
    public BigDecimal lateCharge(BigDecimal figure, LocalDate claimDate, LocalDate dueBy, java.math.RoundingMode rounding) {
        if (figure == null) {
            return null;
        }
        long days = java.time.temporal.ChronoUnit.DAYS.between(dueBy, today);
        long periods = days <= 0 ? 0 : days / LATE_PERIOD_DAYS;
        BigDecimal charge = BigDecimal.ZERO.setScale(2);
        for (long k = 1; k <= periods; k++) {
            BigDecimal pct = latePctOn(dueBy.plusDays(k * LATE_PERIOD_DAYS));
            if (pct.signum() != 0) {
                charge = charge.add(figure.add(charge).multiply(pct).movePointLeft(2).setScale(2, rounding));
            }
        }
        return charge;
    }

    /** A figure with the late charge on top when the claim is OPEN (null stays null: n/a). */
    public BigDecimal withLateCharge(BigDecimal figure, LocalDate claimDate, LocalDate dueBy, boolean open, java.math.RoundingMode rounding) {
        // A correction (a negative figure) takes no late charge.
        if (figure == null || !open || figure.signum() < 0) {
            return figure;
        }
        return figure.add(lateCharge(figure, claimDate, dueBy, rounding)).setScale(2);
    }

    /** A claim's live due from its figure (the rate figure, or the figure a statement bound): the
     *  floored figure (the greater of the floor in force on the claim's date and the figure) plus the
     *  late charge worked out on that floored figure when {@code open}. A correction has no floor and
     *  no late charge (null stays null: n/a). */
    public BigDecimal liveDue(BigDecimal figure, LocalDate claimDate, LocalDate dueBy, boolean open,
            boolean correction, java.math.RoundingMode rounding) {
        if (figure == null || correction) {
            return figure;
        }
        BigDecimal floor = floorOn(claimDate);
        BigDecimal floored = floor != null && figure.compareTo(floor) < 0 ? floor.setScale(2) : figure;
        return withLateCharge(floored, claimDate, dueBy, open, rounding);
    }

    /** A claim's rate figure on an amount at a rate (percent): amount × rate ÷ 100, rounded by
     *  {@code rounding} (see {@link #roundingFor}) to two decimals. The floor is applied before the
     *  late charge (see {@link #liveDue}). */
    public static BigDecimal rateFigure(BigDecimal amount, BigDecimal pct, java.math.RoundingMode rounding) {
        return amount.multiply(pct).movePointLeft(2).setScale(2, rounding);
    }

    public long getLastClaimNumber() { return lastClaimNumber; }

    public long getLastSettleBatch() { return lastSettleBatch; }

    /** Takes the next settle batch number. */
    public long nextSettleBatch() { return ++lastSettleBatch; }
}
