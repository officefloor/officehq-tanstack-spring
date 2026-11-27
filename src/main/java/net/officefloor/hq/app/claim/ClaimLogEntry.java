package net.officefloor.hq.app.claim;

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

/** One line of a claim's status log: a status it took, who made the change, on the sheet's today, and its due then. */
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
    @Column(name = "status", nullable = false, length = 10)
    private ClaimStatus status;

    @Column(name = "by_user", nullable = false, length = 100)
    private String by;

    @Column(name = "on_date", nullable = false)
    private LocalDate on;

    /** The claim's due as computed at that moment; none when it was n/a. */
    @Column(name = "due", precision = 19, scale = 2)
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

    /** This line, for the copy of its claim on another sheet. */
    public ClaimLogEntry copyTo(String sheetId, Long claimId) {
        return new ClaimLogEntry(sheetId, claimId, status, by, on, due);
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
     * The status a claim had at the end of a day, as its log (oldest first) records it: the last
     * status it took on or before that day; none when it was added after it.
     */
    public static ClaimStatus statusAsOf(java.util.List<ClaimLogEntry> log, LocalDate day) {
        ClaimStatus status = null;
        for (ClaimLogEntry e : log) {
            if (!e.on.isAfter(day)) {
                status = e.status;
            }
        }
        return status;
    }

    /** The line as the screen shows it: {@code <STATUS> by <user> on <date> due=<due>}. */
    public String line() {
        return status + " by " + by + " on " + on + " due="
                + (due == null ? "n/a" : due.setScale(2).toPlainString());
    }
}
