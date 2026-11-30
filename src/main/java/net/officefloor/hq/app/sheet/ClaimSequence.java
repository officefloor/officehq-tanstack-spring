package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A per-period claim numbering sequence of a sheet: the last number given out in a period (a null
 *  period: the sequence for claims in no period). */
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

    @Column(name = "last_number", nullable = false)
    private long lastNumber;

    protected ClaimSequence() {
    }

    public ClaimSequence(String sheetId, Long periodId) {
        this.sheetId = sheetId;
        this.periodId = periodId;
    }

    /** Give out the sequence's next number. */
    public long next() {
        return ++lastNumber;
    }
}
