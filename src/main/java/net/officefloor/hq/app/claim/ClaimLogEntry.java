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

/**
 * One line of a claim's status log: a status the claim took, who gave it, on the sheet's today
 * then, and the claim's due as computed at that moment ("n/a" when it had none).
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

    @Column(name = "by_user", nullable = false, length = 100)
    private String by;

    @Column(name = "on_date", nullable = false)
    private LocalDate on;

    @Column(name = "due", nullable = false, length = 40)
    private String due;

    protected ClaimLogEntry() {}

    public ClaimLogEntry(String sheetId, Long claimId, ClaimStatus status, String by, LocalDate on, String due) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.status = status;
        this.by = by;
        this.on = on;
        this.due = due;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public Long getClaimId() { return claimId; }

    public ClaimStatus getStatus() { return status; }

    public String getBy() { return by; }

    public LocalDate getOn() { return on; }

    public String getDue() { return due; }

    /** The line as the screen shows it: {@code <STATUS> by <user> on <date> due=<due>}. */
    public String line() {
        return status + " by " + by + " on " + on + " due=" + due;
    }
}
