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

    protected RateLog() {}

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
