package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;

/** The last sheet-wide claim number a sheet gave out in one fiscal year (FY{@code fiscalYear}). */
@Entity
@Table(name = "claim_number_counter")
@IdClass(ClaimNumberCounter.Key.class)
public class ClaimNumberCounter {

    /** The counter's key: the sheet and the fiscal year. */
    public record Key(String sheetId, int fiscalYear) implements Serializable {
        public Key() { this(null, 0); }
    }

    @Id
    @Column(name = "sheet_id")
    private String sheetId;

    @Id
    @Column(name = "fiscal_year")
    private int fiscalYear;

    @Column(name = "last_number", nullable = false)
    private long lastNumber;

    protected ClaimNumberCounter() {}

    public ClaimNumberCounter(String sheetId, int fiscalYear) {
        this.sheetId = sheetId;
        this.fiscalYear = fiscalYear;
    }

    public String getSheetId() { return sheetId; }

    public int getFiscalYear() { return fiscalYear; }

    public long getLastNumber() { return lastNumber; }

    /** Gives out the number after {@code last} (or after this sheet's own last, if greater). */
    public long takeAfter(long last) {
        lastNumber = Math.max(lastNumber, last) + 1;
        return lastNumber;
    }
}
