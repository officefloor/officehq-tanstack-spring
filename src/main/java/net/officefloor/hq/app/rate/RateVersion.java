package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * An older version of a rate: the value a rate for a grade and from-date held before it was set
 * again. The newest version is the {@link Rate} row itself.
 */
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
    private LocalDate from;

    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "pct", nullable = false, precision = 7, scale = 2)
    private BigDecimal pct;

    @Column(name = "to_date")
    private LocalDate to;

    /** For a forward-only version, the highest claim id when it was saved; null when it applies to every claim. */
    @Column(name = "after_claim")
    private Long afterClaim;

    protected RateVersion() {
    }

    public RateVersion(String sheetId, String grade, LocalDate from, int version, BigDecimal pct, LocalDate to,
            Long afterClaim) {
        this.afterClaim = afterClaim;
        this.sheetId = sheetId;
        this.grade = grade;
        this.from = from;
        this.version = version;
        this.pct = pct;
        this.to = to;
    }

    /** A copy of this version for another sheet; not stored. */
    public RateVersion copyFor(String targetSheetId) {
        return new RateVersion(targetSheetId, grade, from, version, pct, to, afterClaim);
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

    public LocalDate getFrom() {
        return from;
    }

    public int getVersion() {
        return version;
    }

    public BigDecimal getPct() {
        return pct;
    }

    public LocalDate getTo() {
        return to;
    }

    /** For a forward-only version, the highest claim id when it was saved; null when it applies to every claim. */
    public Long getAfterClaim() {
        return afterClaim;
    }
}
