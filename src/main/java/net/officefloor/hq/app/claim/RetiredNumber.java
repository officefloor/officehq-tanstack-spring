package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A place in a numbering series given up by a re-dated claim: never given out again. */
@Entity
@Table(name = "claim_number_retired")
public class RetiredNumber {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "number_series", nullable = false, length = 40)
    private String series;

    @Column(name = "number_seq", nullable = false)
    private int seq;

    protected RetiredNumber() {
    }

    public RetiredNumber(String sheetId, String series, int seq) {
        this.sheetId = sheetId;
        this.series = series;
        this.seq = seq;
    }
}
