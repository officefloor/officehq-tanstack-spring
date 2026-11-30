package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** One line of a claim's status log: the status it took, who made the change, the sheet's today then
 *  and the claim's due as computed at that moment (two decimals, or "n/a"). Never changed once written. */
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
    @Column(nullable = false, length = 10)
    private ClaimStatus status;

    @Column(name = "by_user", nullable = false, length = 200)
    private String by;

    @Column(name = "on_date", nullable = false)
    private LocalDate on;

    @Column(nullable = false, length = 40)
    private String due;

    protected ClaimLogEntry() {
    }

    public ClaimLogEntry(String sheetId, Long claimId, ClaimStatus status, String by, LocalDate on, String due) {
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

    /** The status the claim took. */
    public ClaimStatus getStatus() {
        return status;
    }

    /** The sheet's today when the claim took the status. */
    public LocalDate getOn() {
        return on;
    }

    /** Who made the change. */
    public String getBy() {
        return by;
    }

    /** The claim's due then, as written. */
    public String getDue() {
        return due;
    }

    /** The line as shown: {@code <STATUS> by <user> on <date> due=<due>}. */
    public String text() {
        return status.name() + " by " + by + " on " + on + " due=" + due;
    }
}
