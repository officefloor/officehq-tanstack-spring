package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.person.Grade;

/** One rate set, kept in the order set with the sheet's today then, so the rates can be replayed as of a date. */
@Entity
@Table(name = "rate_change")
public class RateChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Enumerated(EnumType.STRING)
    @Column(name = "grade", nullable = false)
    private Grade grade;

    @Column(name = "from_date")
    private LocalDate from;

    @Column(name = "to_date")
    private LocalDate to;

    @Column(name = "pct", nullable = false, precision = 7, scale = 2)
    private BigDecimal pct;

    /** The sheet's today when the rate was set. */
    @Column(name = "set_on", nullable = false)
    private LocalDate setOn;

    /**
     * Set on a forward-only rate (saved with a from-date on or after the sheet's today): its place
     * in the order claims are added, so it applies only to claims added after it. Null otherwise.
     */
    @Column(name = "forward_seq")
    private Long forwardSeq;

    protected RateChange() {
    }

    public RateChange(String sheetId, Grade grade, LocalDate from, LocalDate to, BigDecimal pct, LocalDate setOn) {
        this.sheetId = sheetId;
        this.grade = grade;
        this.from = from;
        this.to = to;
        this.pct = pct;
        this.setOn = setOn;
    }

    public RateChange(String sheetId, Grade grade, LocalDate from, LocalDate to, BigDecimal pct, LocalDate setOn,
            Long forwardSeq) {
        this(sheetId, grade, from, to, pct, setOn);
        this.forwardSeq = forwardSeq;
    }

    public Long getForwardSeq() {
        return forwardSeq;
    }

    /** Whether the change applies to a claim added at {@code addedSeq} (null: one that applies them all). */
    public boolean appliesTo(Long addedSeq) {
        return forwardSeq == null || addedSeq == null || addedSeq > forwardSeq;
    }

    public Grade getGrade() {
        return grade;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    public BigDecimal getPct() {
        return pct;
    }

    public LocalDate getSetOn() {
        return setOn;
    }
}
