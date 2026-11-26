package net.officefloor.hq.app.sheet;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.FetchType;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

/** A sheet: the unit everything else in the app is kept under. */
@Entity
@Table(name = "sheet")
public class Sheet {

    @Id
    private String id;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's today: every date-dependent decision and default date uses it, never the clock. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The last claim number given out on this sheet (0 before the first). */
    /** Whether a steward has archived the sheet: it stays visible and refuses every change. */
    @Column(name = "archived", nullable = false)
    private boolean archived;

    @Column(name = "last_claim_number", nullable = false)
    private long lastClaimNumber;

    /** The number of the sheet's last settle batch (a bulk settle that settled at least one claim); none before the first. */
    @Column(name = "last_settle_batch")
    private Integer lastSettleBatch;

    /**
     * The dated settings' recorded values (the floor, late percent, terms, each grade's terms, the
     * clerk limit and the cap), each in force from its from-date until the key's next one.
     */
    @OneToMany(mappedBy = "sheet", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    private List<SettingValue> settingValues = new ArrayList<>();

    /**
     * The policy versions: every change to a policy setting ({@link #POLICY_KEYS}), numbered from 1
     * in the order made.
     */
    @OneToMany(mappedBy = "sheet", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    private List<PolicyVersion> policyVersions = new ArrayList<>();

    /** The rounding policy date (none: the sheet's today). */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** Period numbering from this date: claims opened while the sheet's today is on or after it are numbered within their period (none: off). */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** The entry date (none: off): while set, a new claim's default date in place of the sheet's today. */
    @Column(name = "entry_date")
    private LocalDate entryDate;

    /**
     * The parent sheet's id (none: no parent): a grade with no rate in force on a date here takes
     * the parent's rate for that date, then its parent's, up to three levels up. Not dated.
     */
    @Column(name = "parent_id")
    private String parentId;

    /**
     * The sheet this one was cloned from (none: not a clone): a grade with no rate in force on a
     * date here nor on its parents takes the source's rate, then the source's parents', then its
     * own source's, and so on. Set when the clone is made; not dated.
     */
    @Column(name = "cloned_from")
    private String clonedFrom;

    /** The pot (none: no pot): shared out over each balanced pool's members as their cuts. */
    @Column(name = "pot", precision = 14, scale = 2)
    private java.math.BigDecimal pot;

    /** The alert threshold (none: off): a person whose due-total rises above it is alerted. Not dated. */
    @Column(name = "alert_threshold", precision = 14, scale = 2)
    private java.math.BigDecimal alertThreshold;

    /** The fiscal year's start month, 1 to 12 (January unless set); not dated. */
    @Column(name = "fiscal_start_month", nullable = false)
    private int fiscalStartMonth = 1;

    /** Grace days (none: off): a change of today closes each open period whose to-date plus them is before the new today. */
    @Column(name = "grace_days")
    private Integer graceDays;

    /** The escalation gap in days (none: off): reminding a claim whose previous reminder was at least this many days before today escalates it. Not dated. */
    @Column(name = "escalate_after")
    private Integer escalateAfter;

    /** The maximum of open (OPEN or PENDING) claims per person (none: no maximum). Not dated. */
    @Column(name = "max_open")
    private Integer maxOpen;

    /** The mid score threshold (none: off): a person scoring at or above it is MID while both thresholds are set. Not dated. */
    @Column(name = "score_mid")
    private Integer scoreMid;

    /** The high score threshold (none: off): a person scoring at or above it is HIGH while both thresholds are set. Not dated. */
    @Column(name = "score_high")
    private Integer scoreHigh;

    /** The score log switch: while on, a change of today records each person's score on the day being left. Not dated. */
    @Column(name = "score_log", nullable = false)
    private boolean scoreLog;

    /** The review SLA in days (none: off): a REVIEW claim whose review day plus it is before today is review-late. Not dated. */
    @Column(name = "review_sla")
    private Integer reviewSla;

    /** The pending SLA in days; none when off. */
    @Column(name = "pending_sla")
    private Integer pendingSla;

    /** The proof kinds (comma separated; none: off; not dated): a claim above its proof threshold needs a proof of each. */
    @Column(name = "proof_kinds", length = 100)
    private String proofKinds;

    /** The default grade (none: A; not dated): a quick-added person's grade, and a blank import grade's. */
    @Column(name = "default_grade", length = 3)
    private String defaultGrade;

    /** The grades added to the sheet after A, B and C, comma separated, in the order added; none: none added. */
    @Column(name = "added_grades", length = 1000)
    private String addedGrades;

    /** The retired grades, comma separated; none: none retired. */
    @Column(name = "retired_grades", length = 1000)
    private String retiredGrades;

    /**
     * The permission matrix: for an action, the roles (codes, comma separated) that may take it. An
     * action not in it keeps the standing rule ({@link #STANDING_PERMISSIONS}).
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "sheet_permission", joinColumns = @JoinColumn(name = "sheet_id"))
    @MapKeyColumn(name = "perm_action")
    @Column(name = "roles", nullable = false)
    private Map<String, String> permissions = new HashMap<>();

    /** The actions the permission matrix covers, in the order they are shown. */
    public static final List<String> PERMISSION_ACTIONS = List.of("open", "settle", "void", "reassign", "close", "reopen", "today");

    /**
     * The standing rule for each action, while the matrix has no entry for it. An action with none
     * (today) is open to anyone but a viewer, whom every change refuses anyway.
     */
    public static final Map<String, String> STANDING_PERMISSIONS = Map.of(
            "open", "clerk,steward", "settle", "clerk,steward", "void", "clerk,steward",
            "close", "clerk,steward", "reassign", "steward", "reopen", "steward");

    protected Sheet() {}

    public Sheet(String id, String createdBy) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
        this.today = LocalDate.now();
    }

    public String getId() { return id; }

    public String getCreatedBy() { return createdBy; }

    public Instant getCreatedAt() { return createdAt; }

    public LocalDate getToday() { return today; }

    public void setToday(LocalDate today) { this.today = today; }

    public boolean isArchived() { return archived; }

    public void archive() { this.archived = true; }

    /** The last claim number given out on this sheet (0 before the first). */
    public long getLastClaimNumber() { return lastClaimNumber; }

    /** Gives out the number after {@code last} (the last given anywhere in the sheet's tree). */
    public long takeClaimNumberAfter(long last) {
        lastClaimNumber = Math.max(lastClaimNumber, last) + 1;
        return lastClaimNumber;
    }

    public Integer getLastSettleBatch() { return lastSettleBatch; }

    /** Gives out the sheet's next settle batch number (1 for the first). */
    public int takeSettleBatch() {
        lastSettleBatch = lastSettleBatch == null ? 1 : lastSettleBatch + 1;
        return lastSettleBatch;
    }

    public LocalDate getPolicyDate() { return policyDate; }

    public void setPolicyDate(LocalDate policyDate) { this.policyDate = policyDate; }

    public LocalDate getPeriodNumberingFrom() { return periodNumberingFrom; }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) { this.periodNumberingFrom = periodNumberingFrom; }

    public LocalDate getEntryDate() { return entryDate; }

    public void setEntryDate(LocalDate entryDate) { this.entryDate = entryDate; }

    /** A new claim's default date: the entry date when set, else the sheet's today. */
    public LocalDate entryDateInForce() { return entryDate != null ? entryDate : today; }

    public String getParentId() { return parentId; }

    public String getClonedFrom() { return clonedFrom; }

    public void setParentId(String parentId) { this.parentId = parentId; }

    public java.math.BigDecimal getPot() { return pot; }

    public void setPot(java.math.BigDecimal pot) { this.pot = pot; }

    public java.math.BigDecimal getAlertThreshold() { return alertThreshold; }

    public void setAlertThreshold(java.math.BigDecimal alertThreshold) { this.alertThreshold = alertThreshold; }

    public Integer getGraceDays() { return graceDays; }

    public int getFiscalStartMonth() { return fiscalStartMonth; }

    public void setFiscalStartMonth(int fiscalStartMonth) { this.fiscalStartMonth = fiscalStartMonth; }

    /** The fiscal year {@code date} falls in: the calendar year in which that fiscal year's first day falls. */
    public int fiscalYearOf(LocalDate date) {
        return date.getMonthValue() >= fiscalStartMonth ? date.getYear() : date.getYear() - 1;
    }

    public void setGraceDays(Integer graceDays) { this.graceDays = graceDays; }

    public Integer getEscalateAfter() { return escalateAfter; }

    public void setEscalateAfter(Integer escalateAfter) { this.escalateAfter = escalateAfter; }

    public Integer getMaxOpen() { return maxOpen; }

    public void setMaxOpen(Integer maxOpen) { this.maxOpen = maxOpen; }

    public Integer getScoreMid() { return scoreMid; }

    public boolean isScoreLog() { return scoreLog; }

    public void setScoreLog(boolean scoreLog) { this.scoreLog = scoreLog; }

    public void setScoreMid(Integer scoreMid) { this.scoreMid = scoreMid; }

    public Integer getScoreHigh() { return scoreHigh; }

    public void setScoreHigh(Integer scoreHigh) { this.scoreHigh = scoreHigh; }

    public Integer getReviewSla() { return reviewSla; }

    public void setReviewSla(Integer reviewSla) { this.reviewSla = reviewSla; }

    public Integer getPendingSla() { return pendingSla; }

    public void setPendingSla(Integer pendingSla) { this.pendingSla = pendingSla; }

    /** The proof kinds, comma separated; none: off. */
    public String getProofKinds() { return proofKinds; }

    /** The proof kinds as a list; empty when off. */
    public List<String> proofKindList() {
        return proofKinds == null || proofKinds.isBlank() ? List.of() : List.of(proofKinds.split(","));
    }

    public void setProofKinds(String proofKinds) { this.proofKinds = proofKinds; }

    /** The default grade as saved; none: blank (A). */
    public String getDefaultGrade() { return defaultGrade; }

    /**
     * The grade a new person takes when none is given: the default grade, else A; A also when the
     * default grade has been retired.
     */
    public String defaultGradeOrA() {
        return defaultGrade == null || defaultGrade.isBlank() || isGradeRetired(defaultGrade) ? "A" : defaultGrade;
    }

    /** The retired grades, in the order they were retired. */
    public List<String> retiredGradeList() {
        return retiredGrades == null || retiredGrades.isBlank() ? List.of() : List.of(retiredGrades.split(","));
    }

    /** The grades every sheet starts with. */
    public static final List<String> BASE_GRADES = List.of("A", "B", "C");

    /** The sheet's grades: A, B and C, then those added, in the order they were added. */
    public List<String> gradeList() {
        List<String> all = new ArrayList<>(BASE_GRADES);
        if (addedGrades != null && !addedGrades.isBlank()) all.addAll(List.of(addedGrades.split(",")));
        return all;
    }

    /** Whether the grade is one of the sheet's grades. */
    public boolean hasGrade(String grade) {
        return grade != null && gradeList().contains(grade);
    }

    /** Adds a grade (kept once). */
    public void addGrade(String grade) {
        if (hasGrade(grade)) return;
        addedGrades = addedGrades == null || addedGrades.isBlank() ? grade : addedGrades + "," + grade;
    }

    /** Whether the grade has been retired. */
    public boolean isGradeRetired(String grade) {
        return grade != null && retiredGradeList().contains(grade);
    }

    /** Retires the grade (kept once). */
    public void retireGrade(String grade) {
        if (isGradeRetired(grade)) return;
        List<String> all = new ArrayList<>(retiredGradeList());
        all.add(grade);
        retiredGrades = String.join(",", all);
    }

    public void setDefaultGrade(String defaultGrade) { this.defaultGrade = defaultGrade; }

    /** Whether a claim opened now is numbered within its period: the setting is a date, and today is on or after it. */
    public boolean periodNumberingOn() {
        return periodNumberingFrom != null && !today.isBefore(periodNumberingFrom);
    }

    /** The policy date in force: the one set, else the sheet's today. */
    public LocalDate policyDateInForce() { return policyDate != null ? policyDate : today; }

    /** The keys of the dated settings. */
    public static final String FLOOR = "floor";
    public static final String LATE_PCT = "late-pct";
    public static final String TERMS = "terms";
    public static final String CLERK_LIMIT = "clerk-limit";
    public static final String CAP = "cap";
    public static final String PROOF_THRESHOLD = "proof-threshold";
    public static final String NOTE_THRESHOLD = "note-threshold";
    public static final String REVIEW_THRESHOLD = "review-threshold";
    /** The rounding mode: half-up or half-even (none: the policy date decides). */
    public static final String ROUNDING = "rounding";

    /** The key of a grade's own terms. */
    public static String gradeTermsKey(String grade) { return "terms-" + grade; }

    /** The key of a grade's own proof threshold. */
    public static String gradeProofThresholdKey(String grade) { return "proof-threshold-" + grade; }

    /** The key of a grade's own clerk limit. */
    public static String gradeClerkLimitKey(String grade) { return "clerk-limit-" + grade; }

    /** The key of a grade's grace days. */
    public static String gradeGraceKey(String grade) { return "grace-" + grade; }

    private static final BigDecimal START_FLOOR = new BigDecimal("1.00");
    private static final BigDecimal START_LATE_PCT = new BigDecimal("0.00");
    private static final int START_TERMS = 14;

    /**
     * Records a dated setting's value (none: cleared) from a date; one already recorded for that key
     * and from-date is replaced.
     */
    public void record(String key, LocalDate from, String value) {
        for (SettingValue v : settingValues) {
            if (v.getKey().equals(key) && v.getFrom().equals(from)) {
                v.setValue(value);
                return;
            }
        }
        settingValues.add(new SettingValue(this, key, from, value));
    }

    /** The policy settings, versioned together: every change to one of them is a new policy version. */
    public static final Set<String> POLICY_KEYS = Set.of(ROUNDING, FLOOR, CAP, TERMS, LATE_PCT, CLERK_LIMIT);

    /**
     * Notes a change to a setting: one to a policy setting ({@link #POLICY_KEYS}) is the next policy
     * version, setting the value, in force from its from-date (none: on every date); any other key is not versioned.
     */
    public void notePolicyChange(String key, LocalDate from, String value) {
        if (POLICY_KEYS.contains(key)) {
            policyVersions.add(new PolicyVersion(this, getPolicyVersion() + 1, key, from, value));
        }
    }

    /** The current policy version: the number of versions made (0 before the first). */
    public int getPolicyVersion() {
        return policyVersions.stream().mapToInt(PolicyVersion::getNumber).max().orElse(0);
    }

    /** The policy versions, in the order made. */
    public List<PolicyVersion> getPolicyVersions() {
        return policyVersions.stream().sorted(Comparator.comparingInt(PolicyVersion::getNumber)).toList();
    }

    /** The policy version in force on a date: the number of versions whose from-date is on or before it (one with none always counts). */
    public int policyVersionOn(LocalDate date) {
        return (int) policyVersions.stream().filter(v -> v.countsOn(date)).count();
    }

    /** Every recorded value of the dated settings, by key, then from-date. */
    public List<SettingValue> getSettingValues() {
        return settingValues.stream()
                .sorted(Comparator.comparing(SettingValue::getKey).thenComparing(SettingValue::getFrom))
                .toList();
    }

    /** The recorded value of a key in force on a date (the latest from-date on or before it); empty before every one. */
    private Optional<SettingValue> inForce(String key, LocalDate date) {
        return settingValues.stream()
                .filter(v -> v.getKey().equals(key) && date != null && !v.getFrom().isAfter(date))
                .max(Comparator.comparing(SettingValue::getFrom));
    }

    /** The value of a key in force on a date; none when nothing is recorded by then or it was cleared. */
    private String valueOn(String key, LocalDate date) {
        return inForce(key, date).map(SettingValue::getValue).orElse(null);
    }

    /** The floor in force on a date (a claim's live due is at least it): the starting 1.00 before any is recorded. */
    public BigDecimal floorOn(LocalDate date) {
        String v = valueOn(FLOOR, date);
        return v == null ? START_FLOOR : new BigDecimal(v);
    }

    /** The late percent in force on a date: the starting 0.00 before any is recorded. */
    public BigDecimal latePctOn(LocalDate date) {
        String v = valueOn(LATE_PCT, date);
        return v == null ? START_LATE_PCT : new BigDecimal(v);
    }

    /** The sheet's terms in force on a date: the starting 14 before any is recorded. */
    public int termsOn(LocalDate date) {
        String v = valueOn(TERMS, date);
        return v == null ? START_TERMS : Integer.parseInt(v);
    }

    /** A grade's own terms in force on a date; none when it has none then (it uses the sheet's terms). */
    public Integer gradeTermsOn(String grade, LocalDate date) {
        String v = valueOn(gradeTermsKey(grade), date);
        return v == null ? null : Integer.valueOf(v);
    }

    /** The terms in force for a grade on a date: its own, else the sheet's. */
    public int termsFor(String grade, LocalDate date) {
        Integer own = grade == null ? null : gradeTermsOn(grade, date);
        return own != null ? own : termsOn(date);
    }

    /**
     * A grade's grace days in force on a date (a claim of that grade on that date is overdue only once
     * its due-by plus them is before the sheet's today); none when it has none then.
     */
    public Integer gradeGraceOn(String grade, LocalDate date) {
        String v = grade == null ? null : valueOn(gradeGraceKey(grade), date);
        return v == null ? null : Integer.valueOf(v);
    }

    /** The rounding mode in force on a date (half-up or half-even); none: the policy date decides. */
    public String roundingOn(LocalDate date) {
        return valueOn(ROUNDING, date);
    }

    /** The floor in force on the sheet's today. */
    public BigDecimal getFloor() { return floorOn(today); }

    /** The late percent in force on the sheet's today. */
    public BigDecimal getLatePct() { return latePctOn(today); }

    /** The terms in force on the sheet's today. */
    public int getTerms() { return termsOn(today); }

    /** A grade's own terms in force on the sheet's today; none when it has none. */
    public Integer getGradeTerms(String grade) { return gradeTermsOn(grade, today); }

    /** The clerk limit in force on the sheet's today (a clerk settles only a claim whose due is at or below it); none: no limit. */
    public BigDecimal getClerkLimit() { return clerkLimitOn(today); }

    /** The clerk limit in force on a date; none: no limit. */
    public BigDecimal clerkLimitOn(LocalDate date) {
        String v = valueOn(CLERK_LIMIT, date);
        return v == null ? null : new BigDecimal(v);
    }

    /**
     * The clerk limit for a claim of a person of a grade, dated on a date: the grade's own in force on
     * that date when one is set, else the sheet's in force on that date; none: no limit.
     */
    public BigDecimal clerkLimitFor(String grade, LocalDate date) {
        String own = grade == null ? null : valueOn(gradeClerkLimitKey(grade), date);
        return own != null ? new BigDecimal(own) : clerkLimitOn(date);
    }

    /** The cap on a person's due-total in force on the sheet's today; none: no cap. */
    public BigDecimal getCap() { return capOn(today); }

    /** The cap in force on a date; none: no cap. */
    public BigDecimal capOn(LocalDate date) {
        String v = valueOn(CAP, date);
        return v == null ? null : new BigDecimal(v);
    }

    /** Whether a cap has ever been recorded (a person's cap is the one on the date of their latest claim that counts). */
    public boolean hasAnyCap() {
        return settingValues.stream().anyMatch(v -> v.getKey().equals(CAP) && v.getValue() != null);
    }

    /** The proof threshold in force on a date (a claim whose due is above it needs a proof to settle); none: no threshold. */
    public BigDecimal proofThresholdOn(LocalDate date) {
        String v = valueOn(PROOF_THRESHOLD, date);
        return v == null ? null : new BigDecimal(v);
    }

    /**
     * The proof threshold for a claim of a grade dated on a date: the grade's own in force on that
     * date when one is set, else the sheet's in force on that date; none: no threshold.
     */
    public BigDecimal proofThresholdFor(String grade, LocalDate date) {
        String own = grade == null ? null : valueOn(gradeProofThresholdKey(grade), date);
        return own != null ? new BigDecimal(own) : proofThresholdOn(date);
    }

    /** The proof threshold in force on the sheet's today; none: no threshold. */
    public BigDecimal getProofThreshold() { return proofThresholdOn(today); }

    /** The note threshold in force on a date (a claim whose due is above it cannot be opened with an empty note); none: no threshold. */
    public BigDecimal noteThresholdOn(LocalDate date) {
        String v = valueOn(NOTE_THRESHOLD, date);
        return v == null ? null : new BigDecimal(v);
    }

    /** The review threshold in force on a date (a claim whose due is above it goes to REVIEW when opened); none: no threshold. */
    public BigDecimal reviewThresholdOn(LocalDate date) {
        String v = valueOn(REVIEW_THRESHOLD, date);
        return v == null ? null : new BigDecimal(v);
    }

    /** The review threshold in force on the sheet's today; none: no threshold. */
    public BigDecimal getReviewThreshold() { return reviewThresholdOn(today); }

    /** The note threshold in force on the sheet's today; none: no threshold. */
    public BigDecimal getNoteThreshold() { return noteThresholdOn(today); }

    /**
     * A due-total held to the cap, which covers the person's due-total plus their cut total: at most
     * the cap in force on {@code capDate} (the date of the person's latest claim that counts; none:
     * the sheet's today) less the cut total (none: 0.00), not below 0.00, when a cap is in force then;
     * none stays none.
     */
    public BigDecimal capped(BigDecimal dueTotal, BigDecimal cutTotal, LocalDate capDate) {
        BigDecimal allowed = allowance(cutTotal, capOn(capDate != null ? capDate : today));
        return dueTotal == null || allowed == null ? dueTotal : dueTotal.min(allowed);
    }

    /** What a cap leaves for a due-total: the cap less the cut total, not below 0.00; none: no cap. */
    private static BigDecimal allowance(BigDecimal cutTotal, BigDecimal cap) {
        if (cap == null) return null;
        BigDecimal left = cutTotal == null ? cap : cap.subtract(cutTotal);
        return left.signum() < 0 ? BigDecimal.ZERO.setScale(2) : left;
    }

    /** The roles set for an action (comma separated codes); none: the standing rule applies. */
    public String getPermission(String action) { return permissions.get(action); }

    /** Each action's roles as set (none: blank, the standing rule), in the matrix's order. */
    public Map<String, String> getPermissions() {
        Map<String, String> out = new LinkedHashMap<>();
        for (String action : PERMISSION_ACTIONS) out.put(action, permissions.get(action));
        return out;
    }

    /** Sets the roles that may take an action; none (or blank) restores the standing rule. */
    public void setPermission(String action, String roles) {
        if (roles == null || roles.isBlank()) permissions.remove(action);
        else permissions.put(action, roles);
    }

    /** Whether a role (its code) may take an action: by the matrix's entry, else the standing rule. */
    public boolean allows(String action, String role) {
        String roles = permissions.getOrDefault(action, STANDING_PERMISSIONS.get(action));
        if (roles == null) return true;
        Set<String> codes = Arrays.stream(roles.split(",")).map(String::strip).collect(Collectors.toSet());
        return codes.contains(role);
    }
}
