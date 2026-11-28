package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A sheet's rate for a grade: a percent with two decimals, applying from its from-date (none: from the
 * beginning of time).
 */
@Entity
@Table(name = "rate")
public class Rate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "grade", nullable = false)
    private String grade;

    @Column(name = "pct", nullable = false, precision = 9, scale = 2)
    private BigDecimal pct;

    /** The first day the rate applies; none means from the beginning of time. */
    @Column(name = "from_date")
    private LocalDate fromDate;

    /** The last day the rate applies; none means it applies on with no end. */
    @Column(name = "to_date")
    private LocalDate toDate;

    /** How many versions the rate has: this, its newest, and those it replaced (1 when set once). */
    @Column(name = "version", nullable = false)
    private int version = 1;

    /**
     * How far up the sheet's parent chain this rate comes from: 0 its own sheet's, 1 the parent's, 2 the
     * parent's parent, 3 the one above that. Never stored.
     */
    @Transient
    private int level;

    /**
     * Set when the rate is forward-only (saved with a from-date on or after the sheet's today): it applies
     * only to claims added after it was saved, those whose added number is above this. None: it applies
     * to every claim.
     */
    @Column(name = "forward_seq")
    private Long forwardSeq;

    /**
     * For a forward-only rate that replaced another at its grade and from-date, the values that applied
     * to claims added before it, newest first: each {@code pct} (applying to every claim) or
     * {@code pct@seq} (only to claims added after seq), separated by {@code ;}. None or empty: nothing
     * earlier (the claims it does not apply to take an earlier-starting rate).
     */
    @Column(name = "earlier", length = 4000)
    private String earlier;

    protected Rate() {
    }

    /** A copy of this rate, not stored, as inherited from {@code level} sheets up the parent chain. */
    public Rate inherited(int level) {
        Rate copy = new Rate(sheetId, grade, pct, fromDate);
        copy.id = id;
        copy.toDate = toDate;
        copy.version = version;
        copy.level = level;
        copy.forwardSeq = forwardSeq;
        copy.earlier = earlier;
        return copy;
    }

    /**
     * This rate as a claim added at {@code addedSeq} sees it (none: a claim not added yet, which sees
     * the rate as it is now): a copy, not stored, with the percent that applies to that claim and
     * applying to it alike; none when the rate does not apply to the claim at all (it is forward-only and
     * nothing it replaced applied to the claim).
     */
    public Optional<Rate> seenBy(Long addedSeq) {
        if (appliesTo(forwardSeq, addedSeq)) {
            return Optional.of(this);
        }
        for (String[] step : earlierSteps()) {
            if (appliesTo(step[1] == null ? null : Long.valueOf(step[1]), addedSeq)) {
                Rate copy = inherited(level);
                copy.pct = new BigDecimal(step[0]);
                return Optional.of(copy);
            }
        }
        return Optional.empty();
    }

    private static boolean appliesTo(Long forwardSeq, Long addedSeq) {
        return forwardSeq == null || addedSeq == null || addedSeq > forwardSeq;
    }

    public Long getForwardSeq() {
        return forwardSeq;
    }

    public String getEarlier() {
        return earlier;
    }

    /** Set the rate's forward-only number (none: it applies to every claim) and what it replaced. */
    public void setForward(Long forwardSeq, String earlier) {
        this.forwardSeq = forwardSeq;
        this.earlier = earlier;
    }

    /**
     * Give the rate a new percent. For every claim when {@code forwardSeq} is none; else only for claims
     * added after it, those added before keeping what applied to them (this rate's value till now, and
     * what it had kept, when it applied to them).
     */
    public void replace(BigDecimal newPct, Long newForwardSeq) {
        if (newForwardSeq == null) {
            earlier = null;
        } else {
            String kept = pct.toPlainString() + (forwardSeq == null ? "" : "@" + forwardSeq);
            if (forwardSeq != null && earlier != null && !earlier.isBlank()) {
                kept += ";" + earlier;
            }
            earlier = kept;
        }
        forwardSeq = newForwardSeq;
        pct = newPct;
    }

    /** Each earlier value of a forward-only rate (see the field), newest first: its percent and number. */
    public List<String[]> earlierSteps() {
        List<String[]> steps = new ArrayList<>();
        if (earlier != null && !earlier.isBlank()) {
            for (String step : earlier.split(";")) {
                int at = step.indexOf('@');
                steps.add(at < 0 ? new String[] {step, null}
                        : new String[] {step.substring(0, at), step.substring(at + 1)});
            }
        }
        return steps;
    }

    public int getLevel() {
        return level;
    }

    public Rate(String sheetId, String grade, BigDecimal pct, LocalDate fromDate) {
        this.sheetId = sheetId;
        this.grade = grade;
        this.pct = pct;
        this.fromDate = fromDate;
    }

    public LocalDate getFromDate() {
        return fromDate;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public LocalDate getToDate() {
        return toDate;
    }

    public void setToDate(LocalDate toDate) {
        this.toDate = toDate;
    }

    /** Whether the date is on or before this rate's to-date (always, with none). */
    public boolean runsThrough(LocalDate date) {
        return toDate == null || !toDate.isBefore(date);
    }

    /** Whether this rate applies on the given date (its from-date is on or before it). */
    public boolean appliesOn(LocalDate date) {
        return fromDate == null || !fromDate.isAfter(date);
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getGrade() {
        return grade;
    }

    public BigDecimal getPct() {
        return pct;
    }

    /** Make this rate hold an older version again: its percent, to-date and forward-only values. */
    public void restore(RateVersion v) {
        this.pct = v.getPct();
        this.toDate = v.getToDate();
        this.forwardSeq = v.getForwardSeq();
        this.earlier = v.getEarlier();
        this.version = v.getVersion();
    }

    public void setPct(BigDecimal pct) {
        this.pct = pct;
    }
}
