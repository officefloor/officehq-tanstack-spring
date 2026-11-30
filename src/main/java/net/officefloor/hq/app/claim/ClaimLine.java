package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** A line of a claim: a label, a whole quantity (at least 1) and a unit amount (two decimals). */
@Entity
@Table(name = "claim_line")
public class ClaimLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "claim_id", nullable = false)
    private Long claimId;

    @Column(nullable = false, length = 200)
    private String label;

    @Column(nullable = false)
    private int qty;

    @Column(nullable = false, precision = 17, scale = 2)
    private BigDecimal unit;

    protected ClaimLine() {
    }

    public ClaimLine(String sheetId, Long claimId, String label, int qty, BigDecimal unit) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.label = label;
        this.qty = qty;
        this.unit = unit.setScale(2);
    }

    public Long getClaimId() {
        return claimId;
    }

    public String getLabel() {
        return label;
    }

    public int getQty() {
        return qty;
    }

    public BigDecimal getUnit() {
        return unit.setScale(2);
    }

    /** The line's quantity times its unit amount. */
    public BigDecimal total() {
        return getUnit().multiply(BigDecimal.valueOf(qty)).setScale(2);
    }

    /** The line as shown: {@code <label> <qty> x <unit>}. */
    public String line() {
        return label + " " + qty + " x " + getUnit().toPlainString();
    }
}
