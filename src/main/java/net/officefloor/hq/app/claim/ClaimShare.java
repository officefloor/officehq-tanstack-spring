package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** A person a claim is shared with: they hold a share percent (two decimals, above 0.00) of the
 *  claim's due. */
@Entity
@Table(name = "claim_share")
public class ClaimShare {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "claim_id", nullable = false)
    private Long claimId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "share", nullable = false, precision = 5, scale = 2)
    private BigDecimal share;

    protected ClaimShare() {}

    public ClaimShare(String sheetId, Long claimId, Long personId, BigDecimal share) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.personId = personId;
        this.share = share;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public Long getClaimId() { return claimId; }

    public Long getPersonId() { return personId; }

    public BigDecimal getShare() { return share; }

    /** The holder's part of a claim's due: the due times the share divided by 100, rounded half to even. */
    public BigDecimal partOf(BigDecimal due) {
        return due.multiply(share).movePointLeft(2).setScale(2, RoundingMode.HALF_EVEN);
    }

    /** The holder's part of a live (not settled) claim: the claim's amount times the share divided by
     *  100, times the rate of the holder's own grade in force on the claim's date ({@code pct}) divided
     *  by 100, rounded like the claim; 0.00 when their grade has no rate ({@code pct} null). */
    public BigDecimal partAt(BigDecimal amount, BigDecimal pct, RoundingMode rounding) {
        if (pct == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        return amount.multiply(share).multiply(pct).movePointLeft(4).setScale(2, rounding);
    }
}
