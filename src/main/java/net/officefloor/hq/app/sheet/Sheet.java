package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import net.officefloor.hq.app.claim.Claim;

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

    /** The sheet's own "today": every date decision and default date on the sheet uses it. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The last claim number given out on the sheet (0 before any claim is opened). */
    @Column(name = "last_claim_number", nullable = false)
    private long lastClaimNumber;

    /** A clerk settles a claim only when its due is at or below this (two decimals); null: no limit. */
    @Column(name = "clerk_limit", precision = 14, scale = 2)
    private BigDecimal clerkLimit;

    /** A claim's live due is at least this (two decimals); starts at 1.00. */
    @Column(name = "due_floor", nullable = false, precision = 14, scale = 2)
    private BigDecimal floor = new BigDecimal("1.00");

    /** The sheet's terms in days: a claim's due-by is its date plus these; starts at 14. */
    @Column(name = "terms", nullable = false)
    private int terms = 14;

    /** Grade A's own terms in days; null: grade A uses the sheet's terms. */
    @Column(name = "terms_a")
    private Integer termsA;

    /** Grade B's own terms in days; null: grade B uses the sheet's terms. */
    @Column(name = "terms_b")
    private Integer termsB;

    /** Grade C's own terms in days; null: grade C uses the sheet's terms. */
    @Column(name = "terms_c")
    private Integer termsC;

    /** The late percent (two decimals): an overdue claim gains it of its figure per full 30 days
     *  overdue; starts at 0.00. */
    @Column(name = "late_pct", nullable = false, precision = 7, scale = 2)
    private BigDecimal latePct = new BigDecimal("0.00");

    /** The policy date: a claim dated before it rounds half up, one on or after it half to even;
     *  null (blank) means the sheet's today. */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** Period numbering from this date: while the sheet's today is on or after it, a claim opened is
     *  numbered within its period; null (blank) means off. */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** A person's due-total is at most this (two decimals); null (blank): no cap. */
    @Column(name = "due_cap", precision = 14, scale = 2)
    private BigDecimal cap;

    protected Sheet() {
    }

    public Sheet(String id, String createdBy, Instant createdAt, LocalDate today) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.today = today;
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

    public BigDecimal getClerkLimit() {
        return clerkLimit;
    }

    public void setClerkLimit(BigDecimal clerkLimit) {
        this.clerkLimit = clerkLimit;
    }

    public BigDecimal getFloor() {
        return floor;
    }

    public void setFloor(BigDecimal floor) {
        this.floor = floor;
    }

    public int getTerms() {
        return terms;
    }

    public void setTerms(int terms) {
        this.terms = terms;
    }

    public BigDecimal getLatePct() {
        return latePct;
    }

    public void setLatePct(BigDecimal latePct) {
        this.latePct = latePct;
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

    /** How a claim rounding by the given day rounds: half up when the day is before the policy date,
     *  else half to even. */
    public RoundingMode roundingOn(LocalDate day) {
        LocalDate policy = effectivePolicyDate();
        return policy != null && day != null && day.isBefore(policy) ? RoundingMode.HALF_UP : RoundingMode.HALF_EVEN;
    }

    /** A grade's own terms in days, or null when it uses the sheet's terms. */
    public Integer getGradeTerms(String grade) {
        if (grade == null) {
            return null;
        }
        return switch (grade) {
            case "A" -> termsA;
            case "B" -> termsB;
            case "C" -> termsC;
            default -> null;
        };
    }

    /** Set a grade's own terms in days; null makes the grade use the sheet's terms. */
    public void setGradeTerms(String grade, Integer days) {
        switch (grade) {
            case "A" -> termsA = days;
            case "B" -> termsB = days;
            case "C" -> termsC = days;
            default -> throw new IllegalArgumentException("No such grade: " + grade);
        }
    }

    /** The terms in force for a grade: its own, else the sheet's. */
    public int termsFor(String grade) {
        Integer own = getGradeTerms(grade);
        return own != null ? own : terms;
    }

    /** A claim's due-by as fixed when it is created: its date plus the terms of the grade in force. */
    public LocalDate dueBy(LocalDate claimDate, String grade) {
        return claimDate.plusDays(termsFor(grade));
    }

    /**
     * The late charge on a claim with the given figure: when the claim is open (OPEN or PENDING) and its due-by is
     * before the sheet's today, the late percent of the figure for every full 30 days it is overdue,
     * rounded to two decimals by the claim's date (see {@link #roundingOn}); otherwise (or with no figure) 0.00.
     */
    public BigDecimal lateCharge(Claim claim, BigDecimal figure) {
        return lateCharge(claim, figure, claim.getStatus().isOpen());
    }

    /** The late charge a claim with the given figure would bear as an open claim, whatever its status. */
    public BigDecimal lateChargeAsOpen(Claim claim, BigDecimal figure) {
        return lateCharge(claim, figure, true);
    }

    private BigDecimal lateCharge(Claim claim, BigDecimal figure, boolean open) {
        BigDecimal none = BigDecimal.ZERO.setScale(2);
        // A correction (a negative amount) carries no late charge.
        if (figure == null || today == null || !open || claim.isCorrection()) {
            return none;
        }
        LocalDate dueBy = claim.getDueBy();
        if (!dueBy.isBefore(today)) {
            return none;
        }
        long periods = ChronoUnit.DAYS.between(dueBy, today) / 30;
        if (periods == 0 || latePct.signum() == 0) {
            return none;
        }
        return figure.multiply(latePct).multiply(BigDecimal.valueOf(periods)).movePointLeft(2)
                .setScale(2, roundingOn(claim.getDate()));
    }

    /** Give out the sheet's next claim number. */
    public long nextClaimNumber() {
        return ++lastClaimNumber;
    }

    public LocalDate getPeriodNumberingFrom() {
        return periodNumberingFrom;
    }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) {
        this.periodNumberingFrom = periodNumberingFrom;
    }

    /** Whether a claim opened now is numbered within its period: the setting is a date and the
     *  sheet's today is on or after it. */
    public boolean periodNumberingOn() {
        return periodNumberingFrom != null && today != null && !today.isBefore(periodNumberingFrom);
    }

    public BigDecimal getCap() {
        return cap;
    }

    public void setCap(BigDecimal cap) {
        this.cap = cap;
    }

    /** A person's due-total held to the cap: the sum of their figures, or the cap when the sum is
     *  above it; n/a (null) is not capped. */
    public BigDecimal capped(BigDecimal sum) {
        return sum == null || cap == null || sum.compareTo(cap) <= 0 ? sum : cap;
    }
}
