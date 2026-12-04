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

/** One line of a claim's status log: a status it took, who moved it there, the sheet's today then, and its due then. */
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

    @Column(name = "changed_by", nullable = false, length = 100)
    private String changedBy;

    @Column(name = "changed_on", nullable = false)
    private LocalDate changedOn;

    /** The claim's due as computed at the change: two decimals, or n/a. */
    @Column(name = "due", nullable = false, length = 20)
    private String due;

    protected ClaimLogEntry() {
    }

    public ClaimLogEntry(String sheetId, Long claimId, ClaimStatus status, String changedBy, LocalDate changedOn,
            String due) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.status = status;
        this.changedBy = changedBy;
        this.changedOn = changedOn;
        this.due = due;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Long getClaimId() {
        return claimId;
    }

    public ClaimStatus getStatus() {
        return status;
    }

    public String getChangedBy() {
        return changedBy;
    }

    public LocalDate getChangedOn() {
        return changedOn;
    }

    public String getDue() {
        return due;
    }
}
