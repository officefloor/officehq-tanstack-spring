package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A per-period number a claim gave up on being re-dated into another period; never given again. */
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

    @Column(name = "number_seq_n", nullable = false)
    private Long numberSeqN;

    protected RetiredNumber() {
    }

    public RetiredNumber(String sheetId, String numberSeq, Long numberSeqN) {
        this.sheetId = sheetId;
        this.numberSeq = numberSeq;
        this.numberSeqN = numberSeqN;
    }

    public Long getId() {
        return id;
    }

    public String getNumberSeq() {
        return numberSeq;
    }

    public Long getNumberSeqN() {
        return numberSeqN;
    }
}
