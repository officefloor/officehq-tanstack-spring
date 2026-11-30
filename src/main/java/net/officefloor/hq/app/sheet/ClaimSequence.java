package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A claim numbering sequence of a sheet: the last number given out in a period (a null period: the
 *  sequence for claims in no period), or, with a fiscal year (and no period), the last sheet-wide
 *  number given out in that fiscal year. */
@Entity
@Table(name = "claim_sequence")
public class ClaimSequence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "period_id")
    private Long periodId;

    /** The fiscal year of a sheet-wide sequence; null for a period sequence. */
    @Column(name = "fiscal_year")
    private Integer fiscalYear;

    @Column(name = "last_number", nullable = false)
    private long lastNumber;

    protected ClaimSequence() {
    }

    public ClaimSequence(String sheetId, Long periodId) {
        this.sheetId = sheetId;
        this.periodId = periodId;
    }

    /** A sheet-wide sequence of the fiscal year. */
    public static ClaimSequence fiscal(String sheetId, int fiscalYear) {
        ClaimSequence s = new ClaimSequence(sheetId, null);
        s.fiscalYear = fiscalYear;
        return s;
    }

    /** The last number given out (0 before any). */
    public long getLastNumber() {
        return lastNumber;
    }

    /** Record the number just given out. */
    public void setLastNumber(long lastNumber) {
        this.lastNumber = lastNumber;
    }

    /** Give out the sequence's next number. */
    public long next() {
        return ++lastNumber;
    }
}
