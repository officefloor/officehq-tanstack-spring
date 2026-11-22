package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The last place a sheet gave out in a fiscal year's sheet-wide numbering series. */
@Entity
@Table(name = "sheet_fiscal_number")
public class FiscalNumber {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "fiscal_year", nullable = false, length = 20)
    private String fiscalYear;

    @Column(name = "last_number", nullable = false)
    private int lastNumber;

    protected FiscalNumber() {
    }

    public FiscalNumber(String sheetId, String fiscalYear) {
        this.sheetId = sheetId;
        this.fiscalYear = fiscalYear;
    }

    public int getLastNumber() {
        return lastNumber;
    }

    /** Gives out the place after the one given, as this sheet's last in the year. */
    int giveAfter(int last) {
        lastNumber = Math.max(lastNumber, last) + 1;
        return lastNumber;
    }
}
