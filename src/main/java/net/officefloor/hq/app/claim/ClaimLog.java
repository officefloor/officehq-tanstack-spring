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

/** One line of a claim's status log: the status it took, who made the change, the sheet's today
 *  then, and the claim's due as computed at that moment (none: n/a). */
@Entity
@Table(name = "claim_log")
public class ClaimLog {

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
    private String changedBy;

    @Column(name = "changed_on", nullable = false)
    private LocalDate changedOn;

    @Column(name = "due", precision = 14, scale = 2)
    private BigDecimal due;

    protected ClaimLog() {}

    public ClaimLog(String sheetId, Long claimId, ClaimStatus status, String changedBy, LocalDate changedOn,
            BigDecimal due) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.status = status;
        this.changedBy = changedBy;
        this.changedOn = changedOn;
        this.due = due;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public Long getClaimId() { return claimId; }

    public ClaimStatus getStatus() { return status; }

    public String getChangedBy() { return changedBy; }

    public LocalDate getChangedOn() { return changedOn; }

    public BigDecimal getDue() { return due; }
}
