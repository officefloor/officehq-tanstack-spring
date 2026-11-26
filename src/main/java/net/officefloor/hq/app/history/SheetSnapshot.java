package net.officefloor.hq.app.history;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * The sheet's figures as they stood at the end of a day: written when the sheet's today moved off
 * {@code lastDay}, so they hold every change made while the sheet's today was on or before it.
 */
@Entity
@Table(name = "sheet_snapshot")
public class SheetSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "last_day", nullable = false)
    private LocalDate lastDay;

    /** The {@link SheetState}, as JSON. */
    @Lob
    @Column(name = "state", nullable = false)
    private String state;

    /** Every row kept for the sheet then, by table (see {@link SheetTables}), as JSON. */
    @Lob
    @Column(name = "tables")
    private String tables;

    protected SheetSnapshot() {
    }

    public SheetSnapshot(String sheetId, LocalDate lastDay, String state, String tables) {
        this.sheetId = sheetId;
        this.lastDay = lastDay;
        this.state = state;
        this.tables = tables;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public LocalDate getLastDay() {
        return lastDay;
    }

    public String getState() {
        return state;
    }

    public String getTables() {
        return tables;
    }
}
