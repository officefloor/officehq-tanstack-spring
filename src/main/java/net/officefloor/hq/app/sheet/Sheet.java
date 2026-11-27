package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/** A sheet: everything else in the app is kept per sheet. */
@Entity
@Table(name = "sheet")
public class Sheet {

    @Id
    private String id;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's today: every date decision and default date on the sheet uses it, never the clock. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The dated settings recorded on the sheet (see {@link SheetSetting}). */
    @jakarta.persistence.OneToMany(mappedBy = "sheet", fetch = jakarta.persistence.FetchType.EAGER,
            cascade = jakarta.persistence.CascadeType.ALL, orphanRemoval = true)
    private java.util.List<SheetSetting> settings = new java.util.ArrayList<>();

    /**
     * The permission matrix: for an action (see {@link #PERMISSION_ACTIONS}), the roles that may take
     * it, comma separated; an action not in the map keeps its standing rule.
     */
    @jakarta.persistence.ElementCollection(fetch = jakarta.persistence.FetchType.EAGER)
    @jakarta.persistence.CollectionTable(name = "sheet_permission",
            joinColumns = @jakarta.persistence.JoinColumn(name = "sheet_id"))
    @jakarta.persistence.MapKeyColumn(name = "perm_action")
    @Column(name = "roles")
    private java.util.Map<String, String> permissions = new java.util.HashMap<>();

    /** The sheet's policy date: claims dated before it round half up, others half to even; null: the sheet's today. */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** From this date (the sheet's today on or after it), claims opened are numbered within their period; null: off. */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** The sheet's entry date (not dated): while set, a new claim with no date takes it; null: the sheet's today. */
    @Column(name = "entry_date")
    private LocalDate entryDate;

    /** The sheet's grace days (not dated): an open period whose to-date plus them is before a new today closes; null: off. */
    @Column(name = "grace_days")
    private Integer graceDays;

    @Column(name = "escalate_after")
    private Integer escalateAfter;

    /** The review SLA in whole days; null: none (not dated). */
    @Column(name = "review_sla")
    private Integer reviewSla;

    /** The pending SLA in whole days; null: none (not dated). */
    @Column(name = "pending_sla")
    private Integer pendingSla;

    /** The most OPEN or PENDING claims a person may have; null: none (not dated). */
    @Column(name = "max_open")
    private Integer maxOpen;

    /** The score at or above which a person is MID, a whole number; null: blank (not dated). */
    @Column(name = "score_mid")
    private Integer scoreMid;

    /** The score at or above which a person is HIGH, a whole number; null: blank (not dated). */
    @Column(name = "score_high")
    private Integer scoreHigh;

    /** Whether the score log is on (not dated): changing the sheet's today then writes a SCORE line per person. */
    @Column(name = "score_log", nullable = false)
    private boolean scoreLog;

    /** The sheet's proof kinds (not dated): a comma separated list of kinds (receipt, photo); null: none. */
    @Column(name = "proof_kinds")
    private String proofKinds;

    /** The sheet's default grade (not dated): A, B or C; null: A. */
    @Column(name = "default_grade")
    private String defaultGrade;

    /** The sheet's pot (not dated, two decimals): shared out as the cuts of each balanced pool; null: none. */
    @Column(name = "pot", precision = 14, scale = 2)
    private java.math.BigDecimal pot;

    /** The sheet's alert threshold (not dated, two decimals): a due-total crossing above it writes an ALERT; null: off. */
    @Column(name = "alert_threshold", precision = 14, scale = 2)
    private java.math.BigDecimal alertThreshold;

    /** The sheet's fiscal year start month (not dated, 1 to 12); null: 1 (January). */
    @Column(name = "fiscal_start_month")
    private Integer fiscalStartMonth;

    /** Whether a steward has archived the sheet: it stays visible, and every change to it is refused. */
    @Column(name = "archived", nullable = false)
    private boolean archived;

    protected Sheet() {
    }

    public Sheet(String id, String createdBy, Instant createdAt) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.today = LocalDate.ofInstant(createdAt, java.time.ZoneId.systemDefault());
    }

    public String getId() {
        return id;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public LocalDate getToday() {
        return today;
    }

    public void setToday(LocalDate today) {
        this.today = today;
    }

    public boolean isArchived() {
        return archived;
    }

    public void archive() {
        this.archived = true;
    }

    public LocalDate getPolicyDate() {
        return policyDate;
    }

    public void setPolicyDate(LocalDate policyDate) {
        this.policyDate = policyDate;
    }

    /** The policy date in force: the one set, else the sheet's today. */
    public LocalDate effectivePolicyDate() {
        return policyDate != null ? policyDate : today;
    }

    public Integer getEscalateAfter() {
        return escalateAfter;
    }

    public void setEscalateAfter(Integer escalateAfter) {
        this.escalateAfter = escalateAfter;
    }

    public String getDefaultGrade() {
        return defaultGrade;
    }

    public void setDefaultGrade(String defaultGrade) {
        this.defaultGrade = defaultGrade;
    }

    /** The grade a new person takes when none is given: the default grade, else A. */
    public String defaultGradeOrA() {
        return defaultGrade == null ? "A" : defaultGrade;
    }

    public String getProofKinds() {
        return proofKinds;
    }

    public void setProofKinds(String proofKinds) {
        this.proofKinds = proofKinds;
    }

    /** The listed proof kinds, each of which a claim above the proof threshold needs a proof of; empty: none. */
    public java.util.List<String> proofKindList() {
        if (proofKinds == null || proofKinds.isBlank()) {
            return java.util.List.of();
        }
        return java.util.Arrays.stream(proofKinds.split(",")).map(String::strip).filter(k -> !k.isEmpty())
                .distinct().toList();
    }

    public Integer getScoreMid() {
        return scoreMid;
    }

    public void setScoreMid(Integer scoreMid) {
        this.scoreMid = scoreMid;
    }

    public Integer getScoreHigh() {
        return scoreHigh;
    }

    public void setScoreHigh(Integer scoreHigh) {
        this.scoreHigh = scoreHigh;
    }

    public boolean isScoreLog() {
        return scoreLog;
    }

    public void setScoreLog(boolean scoreLog) {
        this.scoreLog = scoreLog;
    }

    public Integer getMaxOpen() {
        return maxOpen;
    }

    public void setMaxOpen(Integer maxOpen) {
        this.maxOpen = maxOpen;
    }

    public Integer getReviewSla() {
        return reviewSla;
    }

    public void setReviewSla(Integer reviewSla) {
        this.reviewSla = reviewSla;
    }

    public Integer getPendingSla() {
        return pendingSla;
    }

    public void setPendingSla(Integer pendingSla) {
        this.pendingSla = pendingSla;
    }

    public Integer getGraceDays() {
        return graceDays;
    }

    public void setGraceDays(Integer graceDays) {
        this.graceDays = graceDays;
    }

    /** The fiscal year start month in force: 1 to 12, 1 unless set. */
    public int getFiscalStartMonth() {
        return fiscalStartMonth == null ? 1 : fiscalStartMonth;
    }

    public void setFiscalStartMonth(Integer fiscalStartMonth) {
        this.fiscalStartMonth = fiscalStartMonth;
    }

    /** The first day of the fiscal year the date falls in. */
    public LocalDate fiscalYearStart(LocalDate date) {
        int m = getFiscalStartMonth();
        int year = date.getMonthValue() >= m ? date.getYear() : date.getYear() - 1;
        return LocalDate.of(year, m, 1);
    }

    /** The name of the fiscal year the date falls in: FY and the calendar year of its first day. */
    public String fiscalYearOf(LocalDate date) {
        return "FY" + fiscalYearStart(date).getYear();
    }

    public java.math.BigDecimal getPot() {
        return pot;
    }

    public void setPot(java.math.BigDecimal pot) {
        this.pot = pot;
    }

    public java.math.BigDecimal getAlertThreshold() {
        return alertThreshold;
    }

    public void setAlertThreshold(java.math.BigDecimal alertThreshold) {
        this.alertThreshold = alertThreshold;
    }

    public LocalDate getPeriodNumberingFrom() {
        return periodNumberingFrom;
    }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) {
        this.periodNumberingFrom = periodNumberingFrom;
    }

    public LocalDate getEntryDate() {
        return entryDate;
    }

    public void setEntryDate(LocalDate entryDate) {
        this.entryDate = entryDate;
    }

    /** The date a new claim takes when none is given: the entry date when set, else the sheet's today. */
    public LocalDate entryDefault() {
        return entryDate != null ? entryDate : today;
    }

    /** Whether claims opened now are numbered within their period. */
    public boolean numbersByPeriod() {
        return periodNumberingFrom != null && !today.isBefore(periodNumberingFrom);
    }

    // ---- Dated settings ----

    public static final String FLOOR = "floor";
    public static final String LATE_PCT = "late-pct";
    public static final String TERMS = "terms";
    public static final String CLERK_LIMIT = "clerk-limit";
    public static final String CAP = "cap";
    public static final String PROOF_THRESHOLD = "proof-threshold";
    public static final String NOTE_THRESHOLD = "note-threshold";
    public static final String REVIEW_THRESHOLD = "review-threshold";
    public static final String ROUNDING = "rounding";

    /** The policy settings, versioned together: every change to one of them is a new policy version. */
    public static final java.util.Set<String> POLICY_KEYS =
            java.util.Set.of(ROUNDING, FLOOR, CAP, TERMS, LATE_PCT, CLERK_LIMIT);

    /**
     * The rounding modes a sheet may set, by name; recorded as their code (1 half-up, 2 half-even) in
     * the dated setting's value, so they are kept, snapshotted and cloned like every other dated setting.
     */
    private static final java.util.List<String> ROUNDING_NAMES = java.util.List.of("half-up", "half-even");

    /** The code a rounding mode name is recorded as; null when blank (none); refused when not a mode. */
    public static java.math.BigDecimal roundingCode(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        int i = ROUNDING_NAMES.indexOf(name.strip());
        if (i < 0) {
            throw new IllegalArgumentException("Not a rounding mode: " + name);
        }
        return java.math.BigDecimal.valueOf(i + 1);
    }

    /** The rounding mode name a recorded code stands for; null for none. */
    public static String roundingName(java.math.BigDecimal code) {
        if (code == null) {
            return null;
        }
        int i = code.intValue() - 1;
        return i >= 0 && i < ROUNDING_NAMES.size() ? ROUNDING_NAMES.get(i) : null;
    }

    /** The rounding mode in force on the date; null when none is (claims round by the policy date). */
    public java.math.RoundingMode roundingOn(LocalDate date) {
        String name = roundingName(settingOn(ROUNDING, date));
        if (name == null) {
            return null;
        }
        return name.equals("half-up") ? java.math.RoundingMode.HALF_UP : java.math.RoundingMode.HALF_EVEN;
    }

    /** The starting values, in force before a key's first from-date; a key not listed starts with none. */
    private static final java.util.Map<String, java.math.BigDecimal> STARTING = java.util.Map.of(
            FLOOR, new java.math.BigDecimal("1.00"),
            LATE_PCT, new java.math.BigDecimal("0.00"),
            TERMS, java.math.BigDecimal.valueOf(14));

    /** The prefix of a grade's grace days key (grace-A, grace-B, grace-C). */
    public static final String GRACE = "grace";

    /** The key of a grade's grace days. */
    public static String gradeGraceKey(String grade) {
        return GRACE + "-" + grade;
    }

    /** The key of a grade's own proof threshold (proof-threshold-A, -B, -C). */
    public static String gradeProofThresholdKey(String grade) {
        return PROOF_THRESHOLD + "-" + grade;
    }

    /** The grade's own proof threshold in force on the date; null when it has none (it uses the sheet's). */
    public java.math.BigDecimal gradeProofThresholdOn(String grade, LocalDate date) {
        return grade == null ? null : settingOn(gradeProofThresholdKey(grade), date);
    }

    /** The key of a grade's own terms. */
    public static String gradeTermsKey(String grade) {
        return TERMS + "-" + grade;
    }

    /**
     * The value of the setting in force on the date: the one recorded with the latest from-date on or
     * before it, else the key's starting value (null when it has none).
     */
    public java.math.BigDecimal settingOn(String key, LocalDate date) {
        SheetSetting best = null;
        for (SheetSetting s : settings) {
            if (s.getKey().equals(key) && !s.getFromDate().isAfter(date)
                    && (best == null || s.getFromDate().isAfter(best.getFromDate()))) {
                best = s;
            }
        }
        return best != null ? best.getValue() : STARTING.get(key);
    }

    /** Record the setting's value from the date (null: none); a value already recorded from that date is replaced. */
    public void recordSetting(String key, LocalDate from, java.math.BigDecimal value) {
        for (SheetSetting s : settings) {
            if (s.getKey().equals(key) && s.getFromDate().equals(from)) {
                s.setValue(value);
                return;
            }
        }
        settings.add(new SheetSetting(this, key, from, value));
    }

    /** Every value recorded for the dated settings. */
    public java.util.List<SheetSetting> getSettings() {
        return java.util.Collections.unmodifiableList(settings);
    }

    /** The clerk limit in force on the sheet's today; null: no limit. */
    public java.math.BigDecimal getClerkLimit() {
        return settingOn(CLERK_LIMIT, today);
    }

    /** The key of a grade's own clerk limit (clerk-limit-A, -B, -C). */
    public static String gradeClerkLimitKey(String grade) {
        return CLERK_LIMIT + "-" + grade;
    }

    /** The grade's own clerk limit in force on the sheet's today; null when it has none (it uses the sheet's). */
    public java.math.BigDecimal gradeClerkLimit(String grade) {
        return grade == null ? null : settingOn(gradeClerkLimitKey(grade), today);
    }

    /**
     * The clerk limit in force on the date (a claim's own date) for a claim of a person of this grade: the
     * grade's own when one is in force then, else the sheet's; null: no limit.
     */
    public java.math.BigDecimal clerkLimitFor(String grade, LocalDate date) {
        java.math.BigDecimal limit = grade == null ? null : settingOn(gradeClerkLimitKey(grade), date);
        return limit != null ? limit : settingOn(CLERK_LIMIT, date);
    }

    /** The cap in force on the sheet's today; null: no cap. */
    public java.math.BigDecimal getCap() {
        return settingOn(CAP, today);
    }

    /** The proof threshold in force on the sheet's today; null: none. */
    public java.math.BigDecimal getProofThreshold() {
        return settingOn(PROOF_THRESHOLD, today);
    }

    /**
     * Whether a claim of this date and due, of a person of this grade, needs a proof before it is settled
     * or approved: its due is above the proof threshold in force on its date — the grade's own when one is
     * in force, else the sheet's (none in force, or a due of n/a, needs none).
     */
    public boolean needsProof(String grade, LocalDate date, java.math.BigDecimal due) {
        java.math.BigDecimal threshold = gradeProofThresholdOn(grade, date);
        if (threshold == null) {
            threshold = settingOn(PROOF_THRESHOLD, date);
        }
        return threshold != null && due != null && due.compareTo(threshold) > 0;
    }

    /** The note threshold in force on the sheet's today; null: none. */
    public java.math.BigDecimal getNoteThreshold() {
        return settingOn(NOTE_THRESHOLD, today);
    }

    /**
     * Whether a claim of this date and due needs a note before it is opened: its due is above the note
     * threshold in force on its date (none in force, or a due of n/a, needs none).
     */
    public boolean needsNote(LocalDate date, java.math.BigDecimal due) {
        java.math.BigDecimal threshold = settingOn(NOTE_THRESHOLD, date);
        return threshold != null && due != null && due.compareTo(threshold) > 0;
    }

    /** The review threshold in force on the sheet's today; null: none. */
    public java.math.BigDecimal getReviewThreshold() {
        return settingOn(REVIEW_THRESHOLD, today);
    }

    /**
     * Whether a claim of this date and due goes to REVIEW when opened: its due is above the review
     * threshold in force on its date (none in force, or a due of n/a, needs no review).
     */
    public boolean needsReview(LocalDate date, java.math.BigDecimal due) {
        java.math.BigDecimal threshold = settingOn(REVIEW_THRESHOLD, date);
        return threshold != null && due != null && due.compareTo(threshold) > 0;
    }

    /** The floor in force on the date. */
    public java.math.BigDecimal floorOn(LocalDate date) {
        return settingOn(FLOOR, date);
    }

    /** The late percent in force on the date. */
    public java.math.BigDecimal latePctOn(LocalDate date) {
        return settingOn(LATE_PCT, date);
    }

    /** The sheet's terms in days in force on the date. */
    public int termsOn(LocalDate date) {
        return settingOn(TERMS, date).intValue();
    }

    /** The grade's own terms in days in force on the date; null when it has none (it uses the sheet's). */
    public Integer gradeTermsOn(String grade, LocalDate date) {
        java.math.BigDecimal own = settingOn(gradeTermsKey(grade), date);
        return own == null ? null : own.intValue();
    }

    /** The grade's grace days in force on the date; null when it has none. */
    public Integer gradeGraceOn(String grade, LocalDate date) {
        java.math.BigDecimal grace = settingOn(gradeGraceKey(grade), date);
        return grace == null ? null : grace.intValue();
    }

    /** The grade's grace days in force on the date; 0 when it has none. */
    public int graceFor(String grade, LocalDate date) {
        java.math.BigDecimal grace = grade == null ? null : settingOn(gradeGraceKey(grade), date);
        return grace == null ? 0 : grace.intValue();
    }

    /** The terms in force on the date for the grade: its own, else the sheet's. */
    public int termsFor(String grade, LocalDate date) {
        Integer own = gradeTermsOn(grade, date);
        return own != null ? own : termsOn(date);
    }

    /**
     * A person's due-total held to the cap in force on the date (the date of their latest claim that counts;
     * null: the sheet's today) less their cut total (not below 0.00): that when the total is above it, else
     * the total (null, n/a, stays null; a null cut total is none).
     */
    public java.math.BigDecimal capped(java.math.BigDecimal dueTotal, java.math.BigDecimal cutTotal, LocalDate capDate) {
        java.math.BigDecimal cap = settingOn(CAP, capDate != null ? capDate : today);
        if (dueTotal == null || cap == null) {
            return dueTotal;
        }
        java.math.BigDecimal held = cutTotal == null ? cap : cap.subtract(cutTotal).max(java.math.BigDecimal.ZERO);
        return dueTotal.compareTo(held) <= 0 ? dueTotal : held.setScale(2);
    }

    // ---- Permission matrix ----

    /** The actions the permission matrix covers. */
    public static final java.util.List<String> PERMISSION_ACTIONS =
            java.util.List.of("open", "settle", "void", "reassign", "close", "reopen", "today");

    /** The roles set for the action, comma separated; null when blank (the standing rule). */
    public String getPermission(String action) {
        return permissions.get(action);
    }

    /** Set the roles for the action (null or blank: back to the standing rule). */
    public void setPermission(String action, String roles) {
        if (roles == null || roles.isBlank()) {
            permissions.remove(action);
        } else {
            permissions.put(action, roles);
        }
    }
}
