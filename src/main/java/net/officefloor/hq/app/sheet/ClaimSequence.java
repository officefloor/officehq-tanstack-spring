package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;

/**
 * One of a sheet's per-period claim number sequences: the last number given out in it. Keyed by the
 * period ({@code period:<id>}), or {@code none} for claims in no period.
 */
@Entity
@Table(name = "claim_sequence")
@IdClass(ClaimSequence.Key.class)
public class ClaimSequence {

    public static class Key implements Serializable {
        private String sheetId;
        private String seqKey;

        protected Key() {
        }

        public Key(String sheetId, String seqKey) {
            this.sheetId = sheetId;
            this.seqKey = seqKey;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(sheetId, k.sheetId) && Objects.equals(seqKey, k.seqKey);
        }

        @Override
        public int hashCode() {
            return Objects.hash(sheetId, seqKey);
        }
    }

    @Id
    @Column(name = "sheet_id")
    private String sheetId;

    @Id
    @Column(name = "seq_key")
    private String seqKey;

    @Column(name = "last_number", nullable = false)
    private long lastNumber;

    protected ClaimSequence() {
    }

    public ClaimSequence(String sheetId, String seqKey) {
        this.sheetId = sheetId;
        this.seqKey = seqKey;
    }

    /** Give out the next number of this sequence. */
    public long takeNext() {
        return ++lastNumber;
    }
}
