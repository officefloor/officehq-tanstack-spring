package net.officefloor.hq.app.claims;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A place in a per-period numbering sequence a claim gave up when re-dated into another period; never given again. */
@Entity
@Table(name = "claim_number_retired")
public class RetiredNumber {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "number_seq", nullable = false)
    private String numberSeq;

    @Column(name = "number_in_seq", nullable = false)
    private int numberInSeq;

    protected RetiredNumber() {}

    public RetiredNumber(String sheetId, String numberSeq, int numberInSeq) {
        this.sheetId = sheetId;
        this.numberSeq = numberSeq;
        this.numberInSeq = numberInSeq;
    }
}
