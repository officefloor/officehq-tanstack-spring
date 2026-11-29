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
import java.math.RoundingMode;
import java.time.LocalDate;

/** One line of a claim's status log: a status it took, who changed it, the sheet's today then, and its due then. */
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

    @Column(name = "by_user", nullable = false, length = 200)
    private String byUser;

    @Column(name = "on_date", nullable = false)
    private LocalDate onDate;

    /** The claim's due as computed when the status was taken; null when n/a. */
    @Column(name = "due", precision = 14, scale = 2)
    private BigDecimal due;

    protected ClaimLogEntry() {}

    public ClaimLogEntry(String sheetId, Long claimId, ClaimStatus status, String byUser, LocalDate onDate, BigDecimal due) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.status = status;
        this.byUser = byUser;
        this.onDate = onDate;
        this.due = due;
    }

    public Long getId() { return id; }
    /** Move the entry, as its claim is transferred, to {@code sheetId}. */
    public void transferTo(String sheetId) { this.sheetId = sheetId; }
    public Long getClaimId() { return claimId; }
    public ClaimStatus getStatus() { return status; }
    public LocalDate getOnDate() { return onDate; }

    /** The line as shown: {@code <STATUS> by <user> on <date> due=<due>} (due {@code n/a} when none). */
    public String line() {
        return status + " by " + byUser + " on " + onDate + " due="
                + (due == null ? "n/a" : due.setScale(2, RoundingMode.HALF_UP).toPlainString());
    }
}
