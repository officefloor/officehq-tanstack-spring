package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * A share of a claim held by another person on the sheet: a percent (two decimals, more than 0.00). The
 * holder's part is the claim's amount times the share at the rate of the holder's own grade (a settled
 * claim's parts stay frozen: see {@link #partOf}); the holder's due-total counts it, the claim's own
 * person's the claim's due less those parts (see the rollup service).
 */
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

    @Column(name = "pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal pct;

    protected ClaimShare() {
    }

    public ClaimShare(String sheetId, Long claimId, Long personId, BigDecimal pct) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.personId = personId;
        this.pct = pct.setScale(2, RoundingMode.UNNECESSARY);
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

    public Long getPersonId() {
        return personId;
    }

    public BigDecimal getPct() {
        return pct;
    }

    /**
     * The holder's frozen part of a settled claim's due: the due times the share divided by 100, rounded half to even
     * to two decimals (none stays none).
     */
    public BigDecimal partOf(BigDecimal due) {
        return due == null ? null : due.multiply(pct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_EVEN);
    }
}
