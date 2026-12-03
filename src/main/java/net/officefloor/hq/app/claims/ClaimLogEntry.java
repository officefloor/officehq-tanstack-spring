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
import java.util.List;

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

    public ClaimStatus getStatus() {
        return status;
    }

    /** The sheet's today when the change was made. */
    public LocalDate getOn() {
        return on;
    }

    /**
     * The status a claim had at the end of {@code day}, by its log (oldest first): the status of the
     * last change made on or before it; null when the claim was not yet added then. A claim with no
     * log at all is taken as it is now ({@code current}).
     */
    public static ClaimStatus statusAt(List<ClaimLogEntry> log, LocalDate day, ClaimStatus current) {
        if (log == null || log.isEmpty()) {
            return current;
        }
        ClaimStatus at = null;
        for (ClaimLogEntry e : log) {
            if (!e.on.isAfter(day)) {
                at = e.status;
            }
        }
        return at;
    }

    /** The line as the screen shows it: &lt;STATUS&gt; by &lt;user&gt; on &lt;date&gt; due=&lt;due&gt; (n/a when none). */
    public String line() {
        return status.name() + " by " + by + " on " + on + " due=" + (due == null ? "n/a" : due.toPlainString());
    }

    /**
     * The sheet's today when the claim was opened, by its log (oldest first): the day of its first
     * change to a status other than DRAFT, VOID or DELETED; its date when the log does not say.
     */
    public static LocalDate openedOn(Claim claim, List<ClaimLogEntry> lines) {
        for (ClaimLogEntry e : lines) {
            if (e.status != ClaimStatus.DRAFT && e.status != ClaimStatus.VOID
                    && e.status != ClaimStatus.DELETED) {
                return e.on;
            }
        }
        return lines.isEmpty() ? claim.getDate() : lines.get(0).on;
    }
}
