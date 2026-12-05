package net.officefloor.hq.app.sheet;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Id;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.ListIndexBase;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/** A sheet: the unit everything else in the app is kept under. */
@Entity
@Table(name = "sheet")
public class Sheet {

    /** The floor a sheet starts with. */
    public static final BigDecimal DEFAULT_FLOOR = new BigDecimal("1.00");

    /** The terms (days) a sheet starts with. */
    public static final int DEFAULT_TERMS = 14;

    @Id
    private String id;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's own today: every date decision and default date on the sheet uses it. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The settings that carry a figure, each value recorded from a date (see {@link DatedSetting}). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "sheet_setting", joinColumns = @JoinColumn(name = "sheet_id"))
    private List<DatedSetting> settings = new ArrayList<>();

    /** The policy versions, in the order made: the version numbered n is at index n - 1. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "sheet_policy_version", joinColumns = @JoinColumn(name = "sheet_id"))
    @OrderColumn(name = "number")
    @ListIndexBase(1)
    private List<PolicyVersion> policyVersions = new ArrayList<>();

    /** The settings versioned together as the sheet's policy: every change to one is a new policy version. */
    public static final List<String> POLICY_KEYS = List.of("rounding", "floor", "cap", "terms", "late-pct", "clerk-limit");

    /** The late percent a sheet starts with. */
    public static final BigDecimal DEFAULT_LATE_PCT = new BigDecimal("0.00");

    /** Days in each late period: an overdue claim is charged once for every full period it is overdue. */
    public static final int LATE_PERIOD_DAYS = 30;

    /** The dated settings keys. */
    public static final String FLOOR = "floor", LATE_PCT = "late-pct", TERMS = "terms", CLERK_LIMIT = "clerk-limit",
            CAP = "cap", PROOF_THRESHOLD = "proof-threshold", NOTE_THRESHOLD = "note-threshold",
            REVIEW_THRESHOLD = "review-threshold";

    /** The grace days key: not dated; blank (none) is off. */
    public static final String GRACE_DAYS = "grace-days";

    /**
     * The sheet's grace days: when its today is changed, every open period whose to-date plus
     * these days is before the new today is closed; null when off.
     */
    public Integer getGraceDays() {
        return inForce(GRACE_DAYS, null).map(DatedSetting::getValue).map(Integer::valueOf).orElse(null);
    }

    /** The escalation gap key: not dated; blank (none) is off. */
    public static final String ESCALATE_AFTER = "escalate-after";

    /**
     * The sheet's escalation gap in days: reminding a claim whose previous reminder was at least this
     * many days before the sheet's today escalates it (once per claim); null when off.
     */
    public Integer getEscalateAfter() {
        return inForce(ESCALATE_AFTER, null).map(DatedSetting::getValue).map(Integer::valueOf).orElse(null);
    }

    /** The review SLA key: not dated; blank (none) is no SLA. */
    public static final String REVIEW_SLA = "review-sla";

    /** The key of the sheet's mid score threshold (a whole number; not dated). */
    public static final String SCORE_MID = "score-mid";

    /** The key of the sheet's high score threshold (a whole number; not dated). */
    public static final String SCORE_HIGH = "score-high";

    /** The key of the sheet's score log switch ("on", or blank for off; not dated). */
    public static final String SCORE_LOG = "score-log";

    /** Whether the sheet's score log is on. */
    public boolean isScoreLog() {
        return inForce(SCORE_LOG, null).map(DatedSetting::getValue).map("on"::equals).orElse(false);
    }

    /** The sheet's mid score threshold, null when blank. */
    public Integer getScoreMid() {
        return inForce(SCORE_MID, null).map(DatedSetting::getValue).map(Integer::valueOf).orElse(null);
    }

    /** The sheet's high score threshold, null when blank. */
    public Integer getScoreHigh() {
        return inForce(SCORE_HIGH, null).map(DatedSetting::getValue).map(Integer::valueOf).orElse(null);
    }

    /**
     * The sheet's review SLA in days: a REVIEW claim whose review day plus these days is before the
     * sheet's today is late for review; null when none.
     */
    public Integer getReviewSla() {
        return inForce(REVIEW_SLA, null).map(DatedSetting::getValue).map(Integer::valueOf).orElse(null);
    }

    /** The pending SLA key: not dated; blank (none) is no SLA. */
    public static final String PENDING_SLA = "pending-sla";

    /**
     * The sheet's pending SLA in days: a PENDING claim whose pending day plus these days is before the
     * sheet's today is late; null when none.
     */
    public Integer getPendingSla() {
        return inForce(PENDING_SLA, null).map(DatedSetting::getValue).map(Integer::valueOf).orElse(null);
    }

    /** The max open claims key: not dated; blank (none) is no maximum. */
    public static final String MAX_OPEN = "max-open";

    /** The most OPEN or PENDING claims a person may have at once; null when none. */
    public Integer getMaxOpen() {
        return inForce(MAX_OPEN, null).map(DatedSetting::getValue).map(Integer::valueOf).orElse(null);
    }

    /** The entry date key: not dated; blank (none) is off. */
    public static final String ENTRY_DATE = "entry-date";

    /** The sheet's entry date: while set, the date a new claim takes in place of the sheet's today; null when off. */
    public LocalDate getEntryDate() {
        return inForce(ENTRY_DATE, null).map(DatedSetting::getValue).map(LocalDate::parse).orElse(null);
    }

    /** The pot key: not dated; blank (none) is no pot. */
    public static final String POT = "pot";

    /** The sheet's pot (two decimals), shared out among each balanced pool's members; null when none. */
    public BigDecimal getPot() {
        return amountOn(POT, null, null);
    }

    /** The proof kinds key: not dated; blank (none) is no kinds required. */
    public static final String PROOF_KINDS = "proof-kinds";

    /**
     * The sheet's proof kinds, in the order listed: while any are set, a claim above the proof threshold
     * needs at least one proof of each before it can be settled or approved; empty when none.
     */
    public List<String> getProofKinds() {
        return inForce(PROOF_KINDS, null).map(DatedSetting::getValue).filter(v -> v != null && !v.isBlank())
                .map(v -> java.util.Arrays.stream(v.split(",")).map(String::trim).filter(k -> !k.isEmpty()).toList())
                .orElse(List.of());
    }

    /** The default grade key: not dated; blank (none) is grade A. */
    public static final String DEFAULT_GRADE = "default-grade";

    /** The grade a person added by the quick-add bar, or by an import line with a blank grade, takes: A unless set. */
    public String getDefaultGrade() {
        String set = getDefaultGradeSet();
        return set == null ? "A" : set;
    }

    /** The default grade as set (A, B or C), null when blank. */
    public String getDefaultGradeSet() {
        return inForce(DEFAULT_GRADE, null).map(DatedSetting::getValue).filter(v -> v != null && !v.isBlank())
                .orElse(null);
    }

    /** The grades every sheet has. */
    public static final List<String> BASE_GRADES = List.of("A", "B", "C");

    /** A grade code a sheet may add: one to three capital letters. */
    public static final String GRADE_CODE = "[A-Z]{1,3}";

    /** The key marking a grade added to the sheet ("yes"; not dated). */
    public static String gradeAddedKey(String grade) {
        return "grade-added-" + grade;
    }

    /** The sheet's grades: A, B and C, then each grade added to it, in code order. */
    public List<String> getGrades() {
        List<String> out = new ArrayList<>(BASE_GRADES);
        String prefix = gradeAddedKey("");
        settings.stream().map(DatedSetting::getKey).filter(k -> k != null && k.startsWith(prefix))
                .map(k -> k.substring(prefix.length())).filter(g -> !out.contains(g)).distinct().sorted()
                .forEach(out::add);
        return out;
    }

    /** Whether the grade is one of the sheet's grades. */
    public boolean hasGrade(String grade) {
        return grade != null && getGrades().contains(grade);
    }

    /** The key marking a grade retired ("yes"; not dated). */
    public static String gradeRetiredKey(String grade) {
        return "grade-retired-" + grade;
    }

    /** Whether the grade is retired: it can no longer be chosen for a new person or in an edit. */
    public boolean isGradeRetired(String grade) {
        return grade != null && inForce(gradeRetiredKey(grade), null).map(DatedSetting::getValue).map("yes"::equals)
                .orElse(false);
    }

    /** The grade a person added by the quick-add bar takes: the default grade, falling back to A when it is retired. */
    public String getQuickAddGrade() {
        String grade = getDefaultGrade();
        return isGradeRetired(grade) ? "A" : grade;
    }

    /** The alert threshold key: not dated; blank (none) is off. */
    public static final String ALERT_THRESHOLD = "alert-threshold";

    /** The sheet's alert threshold (two decimals): a due-total rising above it is alerted; null when off. */
    public BigDecimal getAlertThreshold() {
        return amountOn(ALERT_THRESHOLD, null, null);
    }

    /** The fiscal year start month key: not dated; unset is 1 (January). */
    public static final String FISCAL_START_MONTH = "fiscal-start-month";

    /** The month (1 to 12) the sheet's fiscal year starts in; 1 unless set. */
    public int getFiscalStartMonth() {
        return inForce(FISCAL_START_MONTH, null).map(DatedSetting::getValue).filter(v -> !v.isBlank())
                .map(Integer::valueOf).orElse(1);
    }

    /** The fiscal year a date falls in: named by the calendar year its first day falls in. */
    public int fiscalYearOf(LocalDate date) {
        return date.getMonthValue() >= getFiscalStartMonth() ? date.getYear() : date.getYear() - 1;
    }

    /** The parent key: not dated; blank (none) is no parent. */
    public static final String PARENT = "parent";

    /** The id of the sheet whose rates this one falls back to; null when none. */
    public String getParent() {
        return inForce(PARENT, null).map(DatedSetting::getValue).filter(v -> !v.isBlank()).orElse(null);
    }

    /** The key of a grade's own terms. */
    public static String gradeTermsKey(String grade) {
        return TERMS + "-" + grade;
    }

    /** The sheet's rounding policy date; null (blank) for the sheet's today. */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** From this date (on or before the sheet's today) claims settled are numbered within their period; null: off. */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** An archived sheet: everything stays visible, every change is refused. */
    @Column(name = "archived", nullable = false)
    private boolean archived;

    /** The number of the sheet's last settle batch; 0 while there has been none. */
    @Column(name = "last_settle_batch", nullable = false)
    private int lastSettleBatch;

    /** The sheet this one was cloned from; null when it was not made as a clone. */
    @Column(name = "cloned_from")
    private String clonedFrom;

    /** The sheet this one was cloned from; null when it was not made as a clone. */
    public String getClonedFrom() {
        return clonedFrom;
    }

    public int getLastSettleBatch() {
        return lastSettleBatch;
    }

    protected Sheet() {
    }

    public boolean isArchived() {
        return archived;
    }

    public void setArchived(boolean archived) {
        this.archived = archived;
    }

    public Sheet(String id, String createdBy, Instant createdAt, LocalDate today) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.today = today;
    }

    /**
     * A new sheet, {@code id}, cloned from this one: its today, settings, policy date and period
     * numbering; not archived, with no claim numbered and no settle batch yet. It remembers this
     * sheet as the one it was cloned from.
     */
    public Sheet cloneAs(String id, String createdBy, Instant createdAt) {
        Sheet s = new Sheet(id, createdBy, createdAt, today);
        s.clonedFrom = this.id;
        settings.forEach(d -> s.settings.add(new DatedSetting(d.getKey(), d.getFrom(), d.getValue())));
        policyVersions.forEach(v -> s.policyVersions.add(new PolicyVersion(v.getKey(), v.getFrom(), v.getValue())));
        s.policyDate = policyDate;
        s.periodNumberingFrom = periodNumberingFrom;
        return s;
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

    /** Every value recorded, by key and from-date. */
    public List<DatedSetting> getSettings() {
        return List.copyOf(settings);
    }

    /**
     * Record a setting's value from a date (null: the beginning of time); a value already recorded
     * for the key from that date is replaced, the others are kept.
     */
    public void record(String key, LocalDate from, String value) {
        settings.removeIf(d -> d.getKey().equals(key) && Objects.equals(d.getFrom(), from));
        settings.add(new DatedSetting(key, from, value));
        if (POLICY_KEYS.contains(key)) {
            policyVersions.add(new PolicyVersion(key, from, value));
        }
    }

    /** The current policy version: how many policy versions have been made (0: none). */
    public int getPolicyVersion() {
        return policyVersions.size();
    }

    /** The policy versions, in the order made. */
    public List<PolicyVersion> getPolicyVersions() {
        return List.copyOf(policyVersions);
    }

    /** The policy version in force on a date: how many versions count on it (see {@link PolicyVersion#countsOn}). */
    public int policyVersionOn(LocalDate date) {
        return (int) policyVersions.stream().filter(v -> v.countsOn(date)).count();
    }

    /** The value of a key in force on a date: the latest from-date on or before it; empty when none is. */
    public Optional<DatedSetting> inForce(String key, LocalDate date) {
        DatedSetting best = null;
        for (DatedSetting d : settings) {
            if (!d.getKey().equals(key) || (d.getFrom() != null && (date == null || d.getFrom().isAfter(date)))) {
                continue;
            }
            if (best == null || best.getFrom() == null || (d.getFrom() != null && d.getFrom().isAfter(best.getFrom()))) {
                best = d;
            }
        }
        return Optional.ofNullable(best);
    }

    private BigDecimal amountOn(String key, LocalDate date, BigDecimal start) {
        return inForce(key, date).map(d -> d.getValue() == null ? null : new BigDecimal(d.getValue())).orElse(start);
    }

    /** The largest due a clerk may settle, in force on the sheet's today; null for no limit. */
    public BigDecimal getClerkLimit() {
        return amountOn(CLERK_LIMIT, today, null);
    }

    /** The key of a grade's own clerk limit. */
    public static String gradeClerkLimitKey(String grade) {
        return CLERK_LIMIT + "-" + grade;
    }

    /** A grade's own clerk limit in force on the sheet's today; null when none (blank, or nothing recorded). */
    public BigDecimal getGradeClerkLimit(String grade) {
        return grade == null ? null : amountOn(gradeClerkLimitKey(grade), today, null);
    }

    /**
     * The clerk limit for a claim dated {@code date} of a person of this grade: the grade's own in
     * force on the claim's date when set, else the sheet's in force then; null for none.
     */
    public BigDecimal clerkLimitFor(String grade, LocalDate date) {
        BigDecimal own = grade == null ? null : amountOn(gradeClerkLimitKey(grade), date, null);
        return own != null ? own : amountOn(CLERK_LIMIT, date, null);
    }

    /** The cap in force on the sheet's today; null for none. */
    public BigDecimal getCap() {
        return capOn(today);
    }

    /** The cap in force on a date: a person whose latest counting claim is of that date has a due-total of at most this; null for none. */
    public BigDecimal capOn(LocalDate date) {
        return amountOn(CAP, date, null);
    }

    /** Whether a cap is recorded from any date: then a person's cut total may matter. */
    public boolean hasAnyCap() {
        return settings.stream().anyMatch(d -> d.getKey().equals(CAP) && d.getValue() != null);
    }

    /** The proof threshold in force on the sheet's today; null for none. */
    public BigDecimal getProofThreshold() {
        return proofThresholdOn(today);
    }

    /**
     * The proof threshold in force on a date: a claim of that date whose due is above it cannot be
     * settled or approved while it has no proof; null for none.
     */
    public BigDecimal proofThresholdOn(LocalDate date) {
        return amountOn(PROOF_THRESHOLD, date, null);
    }

    /** The key of a grade's own proof threshold. */
    public static String gradeProofThresholdKey(String grade) {
        return PROOF_THRESHOLD + "-" + grade;
    }

    /** A grade's own proof threshold in force on a date; null when none (blank, or nothing recorded). */
    public BigDecimal gradeProofThresholdOn(String grade, LocalDate date) {
        return grade == null ? null : amountOn(gradeProofThresholdKey(grade), date, null);
    }

    /**
     * The proof threshold for a claim of a grade (its person's grade on the claim's date) dated
     * {@code date}: the grade's own in force then when one is set, else the sheet's; null for none.
     */
    public BigDecimal proofThresholdFor(String grade, LocalDate date) {
        BigDecimal own = gradeProofThresholdOn(grade, date);
        return own != null ? own : proofThresholdOn(date);
    }

    /** The note threshold in force on the sheet's today; null for none. */
    public BigDecimal getNoteThreshold() {
        return noteThresholdOn(today);
    }

    /**
     * The note threshold in force on a date: a claim of that date whose due is above it cannot be
     * opened while its note is empty; null for none.
     */
    public BigDecimal noteThresholdOn(LocalDate date) {
        return amountOn(NOTE_THRESHOLD, date, null);
    }

    /** The review threshold in force on the sheet's today; null for none. */
    public BigDecimal getReviewThreshold() {
        return reviewThresholdOn(today);
    }

    /**
     * The review threshold in force on a date: a claim of that date whose due is above it goes to
     * review when opened instead of open; null for none.
     */
    public BigDecimal reviewThresholdOn(LocalDate date) {
        return amountOn(REVIEW_THRESHOLD, date, null);
    }

    /**
     * A person's due-total in cents held to the cap in force on {@code capDate} (the date of their
     * latest counting claim; null: the sheet's today) less their cut total (in cents), not below 0
     * (unchanged with no cap): the cap covers their due-total plus their cut total.
     */
    public long capped(long cents, long cutCents, LocalDate capDate) {
        BigDecimal cap = capOn(capDate == null ? today : capDate);
        return cap == null ? cents : Math.min(cents, Math.max(0, cap.movePointRight(2).longValueExact() - cutCents));
    }

    /** The floor in force on the sheet's today. */
    public BigDecimal getFloor() {
        return floorOn(today);
    }

    /** The floor in force on a date: a live due of a claim of that date is at least this. */
    public BigDecimal floorOn(LocalDate date) {
        BigDecimal floor = amountOn(FLOOR, date, DEFAULT_FLOOR);
        return floor == null ? DEFAULT_FLOOR : floor;
    }

    /** The sheet's terms in force on its today. */
    public int getTerms() {
        return termsOn(today);
    }

    /** The sheet's terms (days) in force on a date. */
    public int termsOn(LocalDate date) {
        return inForce(TERMS, date).map(DatedSetting::getValue).map(Integer::valueOf).orElse(DEFAULT_TERMS);
    }

    /** The terms (days) for a grade on a date: its own in force then, else the sheet's. */
    public int termsFor(String grade, LocalDate date) {
        if (grade != null) {
            Optional<DatedSetting> own = inForce(gradeTermsKey(grade), date);
            if (own.isPresent() && own.get().getValue() != null) {
                return Integer.parseInt(own.get().getValue());
            }
        }
        return termsOn(date);
    }

    /** The key of a grade's grace days. */
    public static String graceKey(String grade) {
        return "grace-" + grade;
    }

    /** A grade's grace days in force on a date; null when none (blank, or nothing recorded). */
    public Integer graceFor(String grade, LocalDate date) {
        if (grade == null) {
            return null;
        }
        return inForce(graceKey(grade), date).map(DatedSetting::getValue).map(Integer::valueOf).orElse(null);
    }

    /**
     * The date a claim is overdue after and its late periods are counted from: its due-by plus the
     * grace days of its person's grade on the claim's date in force on that date (none: the due-by).
     */
    public LocalDate lateFrom(LocalDate dueBy, String grade, LocalDate claimDate) {
        if (dueBy == null) {
            return null;
        }
        Integer grace = claimDate == null ? null : graceFor(grade, claimDate);
        return grace == null ? dueBy : dueBy.plusDays(grace);
    }

    /** A live due of a claim dated {@code date} raised to the floor in force then; null (n/a) stays null. */
    public BigDecimal floored(BigDecimal due, LocalDate date) {
        BigDecimal floor = floorOn(date);
        return due == null || due.compareTo(floor) >= 0 ? due : floor;
    }

    public LocalDate getPeriodNumberingFrom() {
        return periodNumberingFrom;
    }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) {
        this.periodNumberingFrom = periodNumberingFrom;
    }

    public LocalDate getPolicyDate() {
        return policyDate;
    }

    public void setPolicyDate(LocalDate policyDate) {
        this.policyDate = policyDate;
    }

    /**
     * How a claim's live figures round, by the date they round by (a claim's own date; a
     * correction's, the date of the claim it corrects): by the rounding mode in force on that date
     * when one is; else half up before the policy date, half to even on or after it. A blank policy
     * date is the sheet's today.
     */
    public RoundingMode roundingFor(LocalDate roundDate) {
        RoundingMode mode = roundingModeOn(roundDate);
        return mode != null ? mode : rounding(roundDate, policyDate == null ? today : policyDate);
    }

    /** The rounding mode key: dated; blank (none) leaves rounding to the policy date. */
    public static final String ROUNDING = "rounding";

    /** The rounding mode values a sheet takes. */
    public static final String HALF_UP = "half-up", HALF_EVEN = "half-even";

    /** The rounding mode in force on the sheet's today (half-up or half-even); null for none. */
    public String getRounding() {
        return inForce(ROUNDING, today).map(DatedSetting::getValue).filter(v -> !v.isBlank()).orElse(null);
    }

    /** The rounding mode in force on a date; null when none is (rounding goes by the policy date). */
    public RoundingMode roundingModeOn(LocalDate date) {
        if (date == null) {
            return null;
        }
        String mode = inForce(ROUNDING, date).map(DatedSetting::getValue).orElse(null);
        if (HALF_UP.equals(mode)) {
            return RoundingMode.HALF_UP;
        }
        if (HALF_EVEN.equals(mode)) {
            return RoundingMode.HALF_EVEN;
        }
        return null;
    }

    /** Half up for a date before the policy date, half to even on or after it (or with no date). */
    public static RoundingMode rounding(LocalDate roundDate, LocalDate policy) {
        return roundDate != null && policy != null && roundDate.isBefore(policy) ? RoundingMode.HALF_UP
                : RoundingMode.HALF_EVEN;
    }

    /** The late percent in force on the sheet's today. */
    public BigDecimal getLatePct() {
        return latePctOn(today);
    }

    /** The late percent in force on a date. */
    public BigDecimal latePctOn(LocalDate date) {
        BigDecimal pct = amountOn(LATE_PCT, date, DEFAULT_LATE_PCT);
        return pct == null ? DEFAULT_LATE_PCT : pct;
    }

    /**
     * A claim's figure with its late charge on top: when the claim is OPEN and overdue (its due-by,
     * fixed when it was created, is before the sheet's today), for each full 30 days it is overdue,
     * the late percent in force on that boundary date (the due-by plus 30, 60, 90 ... days) of the
     * figure plus the charges of the boundaries before it (compounding), each rounded to two decimals by the claim's date (see {@link #roundingFor}), the
     * charges added up. The figure itself (null: n/a) is unchanged otherwise. With grace days for the
     * person's grade ({@code grade}, the grade on the claim's date) in force on the claim's date, the
     * due-by plus the grace stands in for the due-by (see {@link #lateFrom}).
     */
    public BigDecimal withLateCharge(BigDecimal figure, boolean open, LocalDate claimDate, LocalDate dueBy, String grade) {
        return figure == null ? null : figure.add(lateCharge(figure, open, lateFrom(dueBy, grade, claimDate), today,
                this::latePctOn, roundingFor(claimDate)));
    }

    /**
     * The late charge on a figure: the sum, over each 30-day boundary past the due-by up to today, of
     * the late percent in force on that boundary of the figure plus the charges of the boundaries
     * before it (compounding), rounded; zero when the claim is not
     * OPEN and overdue a full period.
     */
    public static BigDecimal lateCharge(BigDecimal figure, boolean open, LocalDate dueBy, LocalDate today,
            Function<LocalDate, BigDecimal> latePctOn, RoundingMode rounding) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        if (figure == null || !open || today == null || dueBy == null || !dueBy.isBefore(today)) {
            return total;
        }
        long periods = ChronoUnit.DAYS.between(dueBy, today) / LATE_PERIOD_DAYS;
        for (long n = 1; n <= periods; n++) {
            BigDecimal pct = latePctOn.apply(dueBy.plusDays(n * LATE_PERIOD_DAYS));
            if (pct == null || pct.signum() == 0) {
                continue;
            }
            total = total.add(figure.add(total).multiply(pct).movePointLeft(2).setScale(2, rounding));
        }
        return total;
    }
}
