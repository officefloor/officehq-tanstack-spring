package net.officefloor.hq.app.sheet;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.history.HistoryListener;

/** A sheet: the unit everything else in the app is kept under. */
@Entity
@EntityListeners(HistoryListener.class)
@Table(name = "sheet")
public class Sheet {

    /** The keys of the dated settings. A grade's terms are keyed {@code terms-<grade>}. */
    public static final String FLOOR = "floor";
    public static final String LATE_PCT = "late-pct";
    public static final String TERMS = "terms";
    public static final String CLERK_LIMIT = "clerk-limit";
    public static final String CAP = "cap";
    /** A grade's grace days are keyed {@code grace-<grade>}; blank (null) is none. */
    public static final String GRACE = "grace";
    public static final String PROOF_THRESHOLD = "proof-threshold";
    public static final String NOTE_THRESHOLD = "note-threshold";
    public static final String REVIEW_THRESHOLD = "review-threshold";
    /** The rounding mode; recorded by its {@link Rounding#code()}, blank (null) is none: the policy
     *  date then decides. */
    public static final String ROUNDING = "rounding";

    /** The policy settings: they are versioned together, every change to one of them making a new
     *  {@link PolicyVersion}. */
    public static final java.util.Set<String> POLICY_KEYS = java.util.Set.of(ROUNDING, FLOOR, CAP, TERMS, LATE_PCT,
            CLERK_LIMIT);

    /** A rounding mode a claim's live figures can be set to round by, kept as a dated setting under
     *  its code. */
    public enum Rounding {
        HALF_UP("half-up", 1, RoundingMode.HALF_UP),
        HALF_EVEN("half-even", 2, RoundingMode.HALF_EVEN);

        private final String name;
        private final int code;
        private final RoundingMode mode;

        Rounding(String name, int code, RoundingMode mode) {
            this.name = name;
            this.code = code;
            this.mode = mode;
        }

        /** The mode as entered and shown: half-up or half-even. */
        public String shown() {
            return name;
        }

        /** The value the mode is recorded under. */
        public BigDecimal code() {
            return BigDecimal.valueOf(code).setScale(2);
        }

        public RoundingMode mode() {
            return mode;
        }

        /** The mode entered as {@code name}, if it is one. */
        public static java.util.Optional<Rounding> parse(String name) {
            for (Rounding r : values()) {
                if (r.name.equals(name)) {
                    return java.util.Optional.of(r);
                }
            }
            return java.util.Optional.empty();
        }

        /** The mode recorded under a value; null (blank) or unknown is none. */
        public static Rounding ofCode(BigDecimal value) {
            if (value == null) {
                return null;
            }
            for (Rounding r : values()) {
                if (value.compareTo(BigDecimal.valueOf(r.code)) == 0) {
                    return r;
                }
            }
            return null;
        }
    }

    /** The values a sheet starts with, before any from-date. */
    public static final BigDecimal START_FLOOR = new BigDecimal("1.00");
    public static final BigDecimal START_LATE_PCT = new BigDecimal("0.00");
    public static final int START_TERMS = 14;

    @Id
    private String id;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's own "today": every date decision and default date on the sheet uses it. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The last claim number given out on the sheet (0 before any claim is opened). */
    @Column(name = "last_claim_number", nullable = false)
    private long lastClaimNumber;

    /** The number of the sheet's last bulk-settle batch (0 before any). */
    @Column(name = "last_settle_batch", nullable = false)
    private long lastSettleBatch;

    /** The sheet's dated settings (floor, late percent, terms, each grade's terms, clerk limit, cap):
     *  each value holds from its from-date until the key's next later from-date. */
    @OneToMany(fetch = FetchType.EAGER, cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "sheet_id", referencedColumnName = "id", insertable = false, updatable = false)
    private List<SheetSetting> settings = new ArrayList<>();

    /** The sheet's policy versions, in the order made. */
    @OneToMany(fetch = FetchType.EAGER, cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "sheet_id", referencedColumnName = "id", insertable = false, updatable = false)
    @jakarta.persistence.OrderBy("number ASC")
    private List<PolicyVersion> policyVersions = new ArrayList<>();

    /** The policy date: a claim dated before it rounds half up, one on or after it half to even;
     *  null (blank) means the sheet's today. */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** Period numbering from this date: while the sheet's today is on or after it, a claim opened is
     *  numbered within its period; null (blank) means off. */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** The default date of a new claim, in place of the sheet's today; null when off. */
    @Column(name = "entry_date")
    private LocalDate entryDate;

    /** Grace days: when the sheet's today changes, an open period whose to-date plus these days is
     *  before the new today is closed; null (blank) means off. */
    @Column(name = "grace_days")
    private Integer graceDays;

    /** Escalation gap in days: reminding a claim whose previous reminder was at least this many days
     *  before the sheet's today escalates it (once per claim); null (blank) means off. Not dated. */
    @Column(name = "escalate_after")
    private Integer escalateAfter;

    /** Review SLA in days: a claim in REVIEW whose review day plus these days is before the sheet's
     *  today is late for review; null (blank) means none. Not dated. */
    @Column(name = "review_sla")
    private Integer reviewSla;

    /** Pending SLA in days: a PENDING claim whose pending day plus these days is before the sheet's
     *  today is pending late; null (blank) means none. Not dated. */
    @Column(name = "pending_sla")
    private Integer pendingSla;

    /** The most OPEN or PENDING claims a person may hold at once; null (blank) is none. Not dated. */
    @Column(name = "max_open")
    private Integer maxOpen;

    /** The mid score threshold, a whole number; null (blank) is none. Not dated. */
    @Column(name = "score_mid")
    private Integer scoreMid;

    /** The high score threshold, a whole number; null (blank) is none. Not dated. */
    @Column(name = "score_high")
    private Integer scoreHigh;

    /** The score log switch: while on, changing the sheet's today audits each person's score. */
    @Column(name = "score_log", nullable = false)
    private boolean scoreLog;

    /** The pot, two decimals, shared out over each balanced pool's members; null (blank) is none. */
    /** The fiscal year start month, 1 to 12 (1 unless set); not dated. */
    @Column(name = "fiscal_start_month", nullable = false)
    private int fiscalStartMonth = 1;

    @Column(name = "pot", precision = 14, scale = 2)
    private BigDecimal pot;

    /** The alert threshold, two decimals: a person whose due-total crosses above it is alerted;
     *  null (blank) is off. Not dated. */
    @Column(name = "alert_threshold", precision = 14, scale = 2)
    private BigDecimal alertThreshold;

    /** The proof kinds (comma separated: receipt, photo) a claim above the proof threshold needs at
     *  least one proof of each before it is settled or approved; null (blank) is none. Not dated. */
    @Column(name = "proof_kinds")
    private String proofKinds;

    /** The default grade (A, B or C) a quick-added person, or an imported line with a blank grade,
     *  takes; null (blank) means A. Not dated. */
    @Column(name = "default_grade")
    private String defaultGrade;

    /** The grades retired on the sheet (comma separated, in the order retired); null is none. */
    @Column(name = "retired_grades")
    private String retiredGrades;

    /** The grades added on the sheet beyond A, B and C (comma separated, in the order added); null is none. */
    @Column(name = "added_grades")
    private String addedGrades;

    /** The parent sheet's id, or null for none: its rates stand in where this sheet has none in force. */
    @Column(name = "parent_id")
    private String parentId;

    /** The sheet this one was cloned from (null: not a clone); its rates apply after the parents'. */
    @Column(name = "cloned_from")
    private String clonedFrom;

    /** Archived: everything on the sheet stays visible and every change to it is refused. */
    @Column(name = "archived", nullable = false)
    private boolean archived;

    protected Sheet() {
    }

    public Sheet(String id, String createdBy, Instant createdAt, LocalDate today) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.today = today;
    }

    /** A new sheet under another id carrying this sheet's today and settings (dated settings, policy
     *  date, period numbering, entry date, grace days, pot and the settle-batch count). It starts
     *  unarchived, with no claim numbers given out and no parent: a clone is not placed in a tree. */
    public Sheet cloneAs(String newId, String user, Instant at) {
        Sheet copy = new Sheet(newId, user, at, today);
        for (SheetSetting s : settings) {
            copy.settings.add(new SheetSetting(newId, s.getKey(), s.getFrom(), s.getValue()));
        }
        for (PolicyVersion v : policyVersions) {
            copy.policyVersions.add(new PolicyVersion(newId, v.getNumber(), v.getKey(), v.getFrom(), v.getValue()));
        }
        copy.policyDate = policyDate;
        copy.periodNumberingFrom = periodNumberingFrom;
        copy.entryDate = entryDate;
        copy.graceDays = graceDays;
        copy.escalateAfter = escalateAfter;
        copy.reviewSla = reviewSla;
        copy.pendingSla = pendingSla;
        copy.maxOpen = maxOpen;
        copy.scoreMid = scoreMid;
        copy.scoreHigh = scoreHigh;
        copy.scoreLog = scoreLog;
        copy.pot = pot;
        copy.alertThreshold = alertThreshold;
        copy.proofKinds = proofKinds;
        copy.defaultGrade = defaultGrade;
        copy.retiredGrades = retiredGrades;
        copy.addedGrades = addedGrades;
        copy.fiscalStartMonth = fiscalStartMonth;
        copy.lastSettleBatch = lastSettleBatch;
        copy.clonedFrom = id;
        return copy;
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

    /** The sheet's today as the current request sees it: the screen's preview date while one is
     *  set on a read ({@link Preview}), else the stored today. */
    public LocalDate getToday() {
        return Preview.over(today);
    }

    /** The sheet's real today, as stored: what every change uses, whatever a screen previews. */
    public LocalDate getStoredToday() {
        return today;
    }

    public void setToday(LocalDate today) {
        this.today = today;
    }

    /** The dated settings keyed by from-date for every key, as recorded. */
    public List<SheetSetting> getSettings() {
        return settings;
    }

    /** Record a setting's value from a date; a value already recorded from that date is replaced. */
    public void record(String key, LocalDate from, BigDecimal value) {
        for (SheetSetting s : settings) {
            if (s.getKey().equals(key) && s.getFrom().equals(from)) {
                s.setValue(value);
                return;
            }
        }
        settings.add(new SheetSetting(id, key, from, value));
    }

    /** The sheet's policy versions, in the order made. */
    public List<PolicyVersion> getPolicyVersions() {
        return policyVersions;
    }

    /** The current policy version's number: how many versions have been made (0 before any). */
    public int policyVersion() {
        return policyVersions.stream().mapToInt(PolicyVersion::getNumber).max().orElse(0);
    }

    /** Each policy version's from-date, in number order (null: counts always). */
    public List<LocalDate> policyVersionFromDates() {
        List<LocalDate> dates = new ArrayList<>();
        policyVersions.stream().sorted(java.util.Comparator.comparingInt(PolicyVersion::getNumber))
                .forEach(v -> dates.add(v.getFrom()));
        return dates;
    }

    /** The policy version in force on a day (a claim's date): the number of versions whose
     *  from-date is on or before it (a version with no from-date counts always). */
    public int policyVersionOn(LocalDate day) {
        return (int) policyVersions.stream().filter(v -> v.inForceOn(day)).count();
    }

    /** Make a new policy version for a change to a policy setting from a date; a change to any
     *  other setting makes none. */
    public void versionPolicy(String key, LocalDate from, String value) {
        if (POLICY_KEYS.contains(key)) {
            policyVersions.add(new PolicyVersion(id, policyVersion() + 1, key, from, value));
        }
    }

    /** Replace the policy versions with the given ones: for a copy of the sheet rebuilt as it stood
     *  on a past date (never on a managed sheet). */
    public void restorePolicyVersions(java.util.Collection<PolicyVersion> asOf) {
        this.policyVersions = new ArrayList<>(asOf);
        this.policyVersions.sort(java.util.Comparator.comparingInt(PolicyVersion::getNumber));
    }

    /** Replace the settings with the given ones: for a copy of the sheet rebuilt as it stood on a
     *  past date (never on a managed sheet). */
    public void restoreSettings(java.util.Collection<SheetSetting> asOf) {
        this.settings = new ArrayList<>(asOf);
    }

    /** Whether a key has a value recorded from on or before the day. */
    public boolean recordedOn(String key, LocalDate day) {
        return entryOn(key, day) != null;
    }

    /** The value of a key in force on a day: the one with the latest from-date on or before it, or
     *  {@code start} when there is none (or the day is unknown). */
    public BigDecimal valueOn(String key, LocalDate day, BigDecimal start) {
        SheetSetting in = entryOn(key, day);
        return in == null ? start : in.getValue();
    }

    private SheetSetting entryOn(String key, LocalDate day) {
        if (day == null) {
            return null;
        }
        SheetSetting best = null;
        for (SheetSetting s : settings) {
            if (s.getKey().equals(key) && !s.getFrom().isAfter(day)
                    && (best == null || s.getFrom().isAfter(best.getFrom()))) {
                best = s;
            }
        }
        return best;
    }

    /** A grade's own clerk limit in force on a day, or null when none is set (keyed
     *  {@code clerk-limit-<grade>}). */
    public BigDecimal gradeClerkLimitOn(String grade, LocalDate day) {
        return grade == null ? null : valueOn(CLERK_LIMIT + "-" + grade, day, null);
    }

    /** The clerk limit in force on the sheet's today for a person of a grade: the grade's own when
     *  one is set, else the sheet's; null: no limit. */
    public BigDecimal clerkLimitFor(String grade) {
        return clerkLimitFor(grade, getToday());
    }

    /** The clerk limit in force on a day (a claim's date) for a person of a grade: the grade's own
     *  when one is set, else the sheet's; null: no limit. */
    public BigDecimal clerkLimitFor(String grade, LocalDate day) {
        BigDecimal own = gradeClerkLimitOn(grade, day);
        return own != null ? own : valueOn(CLERK_LIMIT, day, null);
    }

    /** The clerk limit in force on the sheet's today; null: no limit. */
    public BigDecimal getClerkLimit() {
        return valueOn(CLERK_LIMIT, getToday(), null);
    }

    /** The floor in force on a day (a claim's date). */
    public BigDecimal floorOn(LocalDate day) {
        return valueOn(FLOOR, day, START_FLOOR);
    }

    /** The sheet's terms in force on a day. */
    public int termsOn(LocalDate day) {
        return valueOn(TERMS, day, BigDecimal.valueOf(START_TERMS)).intValue();
    }

    /** The late percent in force on a day (a claim's date). */
    public BigDecimal latePctOn(LocalDate day) {
        return valueOn(LATE_PCT, day, START_LATE_PCT);
    }

    public LocalDate getPolicyDate() {
        return policyDate;
    }

    public void setPolicyDate(LocalDate policyDate) {
        this.policyDate = policyDate;
    }

    /** The policy date in force: the one set, else the sheet's today. */
    public LocalDate effectivePolicyDate() {
        return policyDate != null ? policyDate : getToday();
    }

    /** The rounding mode in force on a day, or null when none is (blank). */
    public Rounding roundingModeOn(LocalDate day) {
        return Rounding.ofCode(valueOn(ROUNDING, day, null));
    }

    /** How a claim rounding by the given day rounds: by the rounding mode in force on the day when
     *  there is one, else half up when the day is before the policy date, else half to even. */
    public RoundingMode roundingOn(LocalDate day) {
        Rounding set = roundingModeOn(day);
        if (set != null) {
            return set.mode();
        }
        LocalDate policy = effectivePolicyDate();
        return policy != null && day != null && day.isBefore(policy) ? RoundingMode.HALF_UP : RoundingMode.HALF_EVEN;
    }

    /** A grade's own terms in force on a day, or null when it uses the sheet's terms. */
    public Integer gradeTermsOn(String grade, LocalDate day) {
        if (grade == null) {
            return null;
        }
        BigDecimal v = valueOn(TERMS + "-" + grade, day, null);
        return v == null ? null : v.intValue();
    }

    /** A grade's grace days in force on a day, or null for none. */
    public Integer gradeGraceOn(String grade, LocalDate day) {
        if (grade == null) {
            return null;
        }
        BigDecimal v = valueOn(GRACE + "-" + grade, day, null);
        return v == null ? null : v.intValue();
    }

    /** The day a claim's lateness counts from: its due-by plus the grace days of {@code grade} (its
     *  person's grade on the claim's date) in force on the claim's date; its due-by when none. */
    public LocalDate lateFrom(Claim claim, String grade) {
        LocalDate dueBy = claim.getDueBy();
        if (dueBy == null) {
            return null;
        }
        Integer grace = gradeGraceOn(grade, claim.getDate());
        return grace == null ? dueBy : dueBy.plusDays(grace);
    }

    /** The terms in force for a grade on a day: its own, else the sheet's. */
    public int termsFor(String grade, LocalDate day) {
        Integer own = gradeTermsOn(grade, day);
        return own != null ? own : termsOn(day);
    }

    /** The terms a claim is fixed with when it is created: the person's own terms (when they have
     *  some), else the terms of their grade, else the sheet's, each in force on {@code day}, the day the
     *  claim is created (the sheet's today then). */
    public int termsFor(LocalDate day, String grade, Integer personTerms) {
        return personTerms != null ? personTerms : termsFor(grade, day);
    }

    /**
     * The late charge on a claim with the given figure: when the claim is open (OPEN or PENDING) and its due-by
     * plus its grace ({@link #lateFrom}; {@code grade} is its person's grade on the claim's date) is before the
     * sheet's today, for each full 30 days it is overdue the late percent in force on that boundary date (due-by
     * plus grace plus 30, 60, 90 ... days) of the figure plus the charges of the boundaries before it, each rounded to two decimals by the claim's date
     * and added up (see {@link #roundingOn}); otherwise (or with no figure) 0.00. An open claim bound by a
     * statement bears instead the late charge the statement bound it to.
     */
    public BigDecimal lateCharge(Claim claim, String grade, BigDecimal figure) {
        // An open claim bound by a statement bears the late charge it was bound to, as shown then.
        if (figure != null && claim.isStated() && claim.getStatedLate() != null && claim.getStatus().isOpen()) {
            return claim.getStatedLate();
        }
        // A deferred claim is not overdue, so bears no late charge while deferred.
        return lateCharge(claim, grade, figure, claim.getStatus().isOpen() && !claim.isDeferredOn(getToday()));
    }

    /**
     * A claim's live due from its figure (the rate figure, or the figure a statement bound): the
     * figure raised first to the floor in force on the claim's date, plus the late charge worked out
     * on that floored figure as it stands on the sheet's today. A correction (a negative amount) has
     * no floor; null stays null.
     */
    public BigDecimal liveDue(Claim claim, String grade, BigDecimal figure) {
        if (figure == null) {
            return null;
        }
        BigDecimal base = floored(claim, figure);
        return base.add(lateCharge(claim, grade, base));
    }

    /** A claim's shown due from its figure: a settled claim's frozen figure as it is (it bears no
     *  late charge and no floor), else its {@link #liveDue}. */
    public BigDecimal dueOf(Claim claim, String grade, BigDecimal figure) {
        if (figure == null) {
            return null;
        }
        return claim.getSettledDue() != null ? figure.add(lateCharge(claim, grade, figure))
                : liveDue(claim, grade, figure);
    }

    /** A figure (before its late charge) raised to the floor in force on the claim's date; a
     *  correction has no floor, and null stays null. */
    public BigDecimal floored(Claim claim, BigDecimal due) {
        if (due == null || claim.isCorrection()) {
            return due;
        }
        BigDecimal floor = floorOn(claim.getDate());
        return floor != null && due.compareTo(floor) < 0 ? floor.setScale(2) : due;
    }

    /** The late charge a claim with the given figure would bear as an open claim, whatever its status. */
    public BigDecimal lateChargeAsOpen(Claim claim, String grade, BigDecimal figure) {
        return lateCharge(claim, grade, figure, true);
    }

    private BigDecimal lateCharge(Claim claim, String grade, BigDecimal figure, boolean open) {
        BigDecimal none = BigDecimal.ZERO.setScale(2);
        // A correction (a negative amount) carries no late charge.
        // A claim whose late charge was waived bears none.
        if (figure == null || getToday() == null || !open || claim.isCorrection() || claim.isWaived()) {
            return none;
        }
        // Lateness counts from the due-by plus the grace of the claim's grade on its date.
        LocalDate dueBy = lateFrom(claim, grade);
        if (!dueBy.isBefore(getToday())) {
            return none;
        }
        long periods = ChronoUnit.DAYS.between(dueBy, getToday()) / 30;
        RoundingMode rounding = roundingOn(claim.getDate());
        BigDecimal total = none;
        for (long k = 1; k <= periods; k++) {
            // Each full 30 days bears the late percent in force on its boundary date of the figure plus the
            // charges of the boundaries before it (compounding), rounded like the claim.
            BigDecimal latePct = latePctOn(dueBy.plusDays(30 * k));
            if (latePct.signum() != 0) {
                total = total.add(figure.add(total).multiply(latePct).movePointLeft(2).setScale(2, rounding));
            }
        }
        return total;
    }

    /** Give out the sheet's next bulk-settle batch number. */
    public long nextSettleBatch() {
        return ++lastSettleBatch;
    }

    public long getLastSettleBatch() {
        return lastSettleBatch;
    }

    /** Give out the sheet's next claim number: the next after the given last number given out
     *  anywhere in the sheet's tree (or on the sheet itself, should that be higher). */
    public long nextClaimNumber(long lastInTree) {
        lastClaimNumber = Math.max(lastClaimNumber, lastInTree) + 1;
        return lastClaimNumber;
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

    public Integer getMaxOpen() {
        return maxOpen;
    }

    public void setMaxOpen(Integer maxOpen) {
        this.maxOpen = maxOpen;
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

    public Integer getEscalateAfter() {
        return escalateAfter;
    }

    public void setEscalateAfter(Integer escalateAfter) {
        this.escalateAfter = escalateAfter;
    }

    public Integer getGraceDays() {
        return graceDays;
    }

    public void setGraceDays(Integer graceDays) {
        this.graceDays = graceDays;
    }

    public int getFiscalStartMonth() {
        return fiscalStartMonth;
    }

    public void setFiscalStartMonth(int fiscalStartMonth) {
        this.fiscalStartMonth = fiscalStartMonth;
    }

    public BigDecimal getPot() {
        return pot;
    }

    public void setPot(BigDecimal pot) {
        this.pot = pot;
    }

    public String getProofKinds() {
        return proofKinds;
    }

    public void setProofKinds(String proofKinds) {
        this.proofKinds = proofKinds;
    }

    public String getDefaultGrade() {
        return defaultGrade;
    }

    public void setDefaultGrade(String defaultGrade) {
        this.defaultGrade = defaultGrade;
    }

    /** The grade a new person takes when none is given: the default grade, or A when blank. */
    public String defaultGradeOrA() {
        return defaultGrade == null || defaultGrade.isBlank() ? "A" : defaultGrade;
    }

    /** The grade a new person takes when none is given: the default grade, falling back to A when
     *  blank or retired. */
    public String gradeForNewPerson() {
        String grade = defaultGradeOrA();
        return isGradeRetired(grade) ? "A" : grade;
    }

    /** The grades every sheet starts with. */
    public static final java.util.List<String> BASE_GRADES = java.util.List.of("A", "B", "C");

    /** Every grade on the sheet, in order: A, B and C, then those added, in the order added. */
    public java.util.List<String> gradeList() {
        java.util.List<String> list = new java.util.ArrayList<>(BASE_GRADES);
        if (addedGrades != null && !addedGrades.isBlank()) {
            list.addAll(java.util.List.of(addedGrades.split(",")));
        }
        return java.util.List.copyOf(list);
    }

    public boolean isGrade(String grade) {
        return gradeList().contains(grade);
    }

    /** Add a grade (one not already a grade). */
    public void addGrade(String grade) {
        addedGrades = addedGrades == null || addedGrades.isBlank() ? grade : addedGrades + "," + grade;
    }

    /** The grades retired on the sheet, in the order retired. */
    public java.util.List<String> retiredGradeList() {
        return retiredGrades == null || retiredGrades.isBlank() ? java.util.List.of()
                : java.util.List.of(retiredGrades.split(","));
    }

    public boolean isGradeRetired(String grade) {
        return retiredGradeList().contains(grade);
    }

    /** Retire a grade (one not already retired). */
    public void retireGrade(String grade) {
        java.util.List<String> list = new java.util.ArrayList<>(retiredGradeList());
        list.add(grade);
        retiredGrades = String.join(",", list);
    }

    /** The proof kinds listed, in order; empty when none. */
    public java.util.List<String> proofKindList() {
        return proofKinds == null || proofKinds.isBlank() ? java.util.List.of() : java.util.List.of(proofKinds.split(","));
    }

    public BigDecimal getAlertThreshold() {
        return alertThreshold;
    }

    public void setAlertThreshold(BigDecimal alertThreshold) {
        this.alertThreshold = alertThreshold;
    }

    public String getClonedFrom() {
        return clonedFrom;
    }

    public String getParentId() {
        return parentId;
    }

    public void setParentId(String parentId) {
        this.parentId = parentId;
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

    /** The date a new claim takes when none is given: the entry date while set, else the sheet's today. */
    public LocalDate entryDateOrToday() {
        return entryDate != null ? entryDate : getToday();
    }

    /** Whether a claim opened now is numbered within its period: the setting is a date and the
     *  sheet's today is on or after it. */
    public boolean periodNumberingOn() {
        return periodNumberingFrom != null && getToday() != null && !getToday().isBefore(periodNumberingFrom);
    }

    /** The proof threshold in force on a day (a claim's date); null: none. */
    public BigDecimal proofThresholdOn(LocalDate day) {
        return valueOn(PROOF_THRESHOLD, day, null);
    }

    /** A grade's own proof threshold in force on a day, or null when none is set (keyed
     *  {@code proof-threshold-<grade>}). */
    public BigDecimal gradeProofThresholdOn(String grade, LocalDate day) {
        return grade == null ? null : valueOn(PROOF_THRESHOLD + "-" + grade, day, null);
    }

    /** The proof threshold in force for a claim of a grade dated on a day: the grade's own when one
     *  is set, else the sheet's; null: none. */
    public BigDecimal proofThresholdFor(String grade, LocalDate day) {
        BigDecimal own = gradeProofThresholdOn(grade, day);
        return own != null ? own : proofThresholdOn(day);
    }

    /** The proof threshold in force on the sheet's today, or null for none. */
    public BigDecimal getProofThreshold() {
        return valueOn(PROOF_THRESHOLD, getToday(), null);
    }

    /** The note threshold in force on a day (a claim's date); null: none. */
    public BigDecimal noteThresholdOn(LocalDate day) {
        return valueOn(NOTE_THRESHOLD, day, null);
    }

    /** The note threshold in force on the sheet's today, or null for none. */
    public BigDecimal getNoteThreshold() {
        return valueOn(NOTE_THRESHOLD, getToday(), null);
    }

    /** The review threshold in force on a day (a claim's date); null: none. */
    public BigDecimal reviewThresholdOn(LocalDate day) {
        return valueOn(REVIEW_THRESHOLD, day, null);
    }

    /** The review threshold in force on the sheet's today, or null for none. */
    public BigDecimal getReviewThreshold() {
        return valueOn(REVIEW_THRESHOLD, getToday(), null);
    }

    /** The cap in force on the sheet's today; null: no cap. */
    public BigDecimal getCap() {
        return valueOn(CAP, getToday(), null);
    }

    /** A person's due-total held to the cap less their cut total ({@code cutTotal}, null for
     *  none), not below 0.00: the sum of their figures, or that when the sum is above it; n/a
     *  (null) is not capped. */
    public BigDecimal capped(BigDecimal sum, BigDecimal cutTotal) {
        return capped(sum, cutTotal, getToday());
    }

    /** The cap in force on a day (the date of a person's latest claim that counts); null: no cap. */
    public BigDecimal capOn(LocalDate day) {
        return valueOn(CAP, day, null);
    }

    /** As {@link #capped(BigDecimal, BigDecimal)}, held to the cap in force on {@code day}: the
     *  date of the person's latest claim that counts (the sheet's today when they have none). */
    public BigDecimal capped(BigDecimal sum, BigDecimal cutTotal, LocalDate day) {
        BigDecimal cap = capOn(day == null ? getToday() : day);
        if (sum == null || cap == null) {
            return sum;
        }
        BigDecimal held = cutTotal == null ? cap : cap.subtract(cutTotal);
        if (held.signum() < 0) {
            held = BigDecimal.ZERO.setScale(2);
        }
        return sum.compareTo(held) <= 0 ? sum : held;
    }

    public boolean isArchived() {
        return archived;
    }

    public void archive() {
        this.archived = true;
    }
}
