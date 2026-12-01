package net.officefloor.hq.app.claims;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A number a claim gave up when re-dated into another period's series: never given again. */
@Entity
@Table(name = "claim_number_retired")
public class RetiredNumber {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "number_series", nullable = false)
    private String series;

    @Column(name = "number_seq", nullable = false)
    private Long seq;

    protected RetiredNumber() {
    }

    public RetiredNumber(String sheetId, String series, Long seq) {
        this.sheetId = sheetId;
        this.series = series;
        this.seq = seq;
    }
}
