package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** An older version of a sheet's rate for a grade and from-date: the value a later setting replaced. */
@Entity
@Table(name = "rate_version")
public class RateVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "grade", nullable = false)
    private String grade;

    @Column(name = "from_date")
    private LocalDate fromDate;

    @Column(name = "version_no", nullable = false)
    private int versionNo;

    @Column(name = "pct", nullable = false, precision = 14, scale = 2)
    private BigDecimal pct;

    @Column(name = "to_date")
    private LocalDate toDate;

    /** As {@link Rate#getForwardAfter}: set when this version was saved forward-only. */
    @Column(name = "forward_after")
    private Long forwardAfter;

    protected RateVersion() {}

    /** The rate's current value, kept as the version it is before being replaced. */
    public RateVersion(Rate rate) {
        this.sheetId = rate.getSheetId();
        this.grade = rate.getGrade();
        this.fromDate = rate.getFromDate();
        this.versionNo = rate.getVersionNo();
        this.pct = rate.getPct();
        this.toDate = rate.getToDate();
        this.forwardAfter = rate.getForwardAfter();
    }

    public String getSheetId() { return sheetId; }

    public Long getForwardAfter() { return forwardAfter; }

    /** This version as a detached rate. */
    public Rate asRate() {
        Rate r = new Rate(sheetId, grade, fromDate, pct);
        r.setToDate(toDate);
        r.setForwardAfter(forwardAfter);
        return r;
    }

    public Long getId() { return id; }

    public String getGrade() { return grade; }

    public LocalDate getFromDate() { return fromDate; }

    public int getVersionNo() { return versionNo; }

    public BigDecimal getPct() { return pct; }

    public LocalDate getToDate() { return toDate; }
}
