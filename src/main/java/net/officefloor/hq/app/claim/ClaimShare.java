package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** A share of a claim held by another person on the sheet: their share (two decimals, more than 0.00) of its due. */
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

    protected ClaimShare() {
    }

    public ClaimShare(String sheetId, Long claimId, Long personId, BigDecimal share) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.personId = personId;
        this.share = share.setScale(2, RoundingMode.UNNECESSARY);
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

    public BigDecimal getShare() {
        return share;
    }

    /** The share is held by another person (a merge). */
    public void moveTo(Long personId) {
        this.personId = personId;
    }

    /** The holder's part of a due (in cents): the due times the share divided by 100, rounded half to even. */
    public long partOf(long dueCents) {
        return BigDecimal.valueOf(dueCents).multiply(share).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_EVEN)
                .longValueExact();
    }

    /**
     * The holder's part of a live claim (in cents): the claim's amount times the share divided by 100, times
     * the rate of the holder's grade in force on its date divided by 100, rounded like the claim (0 with no rate).
     */
    public long partAt(BigDecimal amount, BigDecimal pct, RoundingMode rounding) {
        if (pct == null) {
            return 0;
        }
        return amount.multiply(share).multiply(pct).movePointLeft(4).setScale(2, rounding).movePointRight(2)
                .longValueExact();
    }
}
