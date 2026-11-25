package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** One rate set on a sheet, in the order set, with the sheet's today then: the rates as they stood at
 *  the end of a date are rebuilt from the ones set on or before it. */
@Entity
@Table(name = "rate_log")
public class RateLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "grade", nullable = false)
    private String grade;

    @Column(name = "pct", nullable = false, precision = 14, scale = 2)
    private BigDecimal pct;

    @Column(name = "from_date")
    private LocalDate fromDate;

    @Column(name = "to_date")
    private LocalDate toDate;

    @Column(name = "forward_after")
    private Long forwardAfter;

    @Column(name = "recorded_on", nullable = false)
    private LocalDate recordedOn;

    /** Whether this entry is a withdrawal of the newest version: it carries the version that applies
     *  again (or, when {@link #removed}, the one withdrawn, the rate being gone). */
    @Column(name = "withdrawn", nullable = false)
    private boolean withdrawn;

    /** Set on a withdrawal that left no version: the grade's rate for the from-date is gone. */
    @Column(name = "removed", nullable = false)
    private boolean removed;

    protected RateLog() {}

    /** A withdrawal of the rate's newest version: {@code rate} is the version that applies again, or
     *  (when {@code removed}) the one withdrawn. */
    public static RateLog withdrawal(Rate rate, LocalDate recordedOn, boolean removed) {
        RateLog l = new RateLog(rate, recordedOn);
        l.withdrawn = true;
        l.removed = removed;
        return l;
    }

    public boolean isWithdrawn() { return withdrawn; }

    public boolean isRemoved() { return removed; }

    public RateLog(Rate rate, LocalDate recordedOn) {
        this.sheetId = rate.getSheetId();
        this.grade = rate.getGrade();
        this.pct = rate.getPct();
        this.fromDate = rate.getFromDate();
        this.toDate = rate.getToDate();
        this.recordedOn = recordedOn;
        this.forwardAfter = rate.getForwardAfter();
    }

    public Long getForwardAfter() { return forwardAfter; }

    public Long getId() { return id; }

    public String getGrade() { return grade; }

    public BigDecimal getPct() { return pct; }

    public LocalDate getFromDate() { return fromDate; }

    public LocalDate getToDate() { return toDate; }

    public LocalDate getRecordedOn() { return recordedOn; }
}
