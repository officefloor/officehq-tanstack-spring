package net.officefloor.hq.app.claims;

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

/**
 * One line of a claim's status log: a status it took, who made the change, the sheet's today then,
 * and the claim's due as computed at that moment (null when n/a).
 */
@Entity
@Table(name = "claim_log")
public class ClaimLogEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "claim_id", nullable = false)
    private Long claimId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ClaimStatus status;

    @Column(name = "changed_by", nullable = false)
    private String by;

    @Column(name = "changed_on", nullable = false)
    private LocalDate on;

    @Column(name = "due", precision = 17, scale = 2)
    private BigDecimal due;

    protected ClaimLogEntry() {
    }

    public ClaimLogEntry(String sheetId, Long claimId, ClaimStatus status, String by, LocalDate on, BigDecimal due) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.status = status;
        this.by = by;
        this.on = on;
        this.due = due;
    }

    public Long getClaimId() {
        return claimId;
    }

    /** The line as the screen shows it: &lt;STATUS&gt; by &lt;user&gt; on &lt;date&gt; due=&lt;due&gt; (n/a when none). */
    public String line() {
        return status.name() + " by " + by + " on " + on + " due=" + (due == null ? "n/a" : due.toPlainString());
    }
}
