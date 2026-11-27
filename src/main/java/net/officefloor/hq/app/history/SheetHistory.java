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
 * The sheet as it stood when its today changed from {@code todayBefore} to {@code todayAfter}: every
 * change made while the sheet's today was {@code todayBefore} (or earlier) is in its state.
 */
@Entity
@Table(name = "sheet_history")
public class SheetHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "today_before", nullable = false)
    private LocalDate todayBefore;

    @Column(name = "today_after", nullable = false)
    private LocalDate todayAfter;

    /** The sheet's state then, as JSON (see {@link HistoryService.State}). */
    @Lob
    @Column(name = "state", nullable = false)
    private String state;

    /** Every stored row of the sheet then, as JSON (see {@link SheetTables}); none for records made before it was kept. */
    @Lob
    @Column(name = "tables")
    private String tables;

    protected SheetHistory() {
    }

    public SheetHistory(String sheetId, LocalDate todayBefore, LocalDate todayAfter, String state, String tables) {
        this.tables = tables;
        this.sheetId = sheetId;
        this.todayBefore = todayBefore;
        this.todayAfter = todayAfter;
        this.state = state;
    }

    public Long getId() {
        return id;
    }

    public LocalDate getTodayBefore() {
        return todayBefore;
    }

    public LocalDate getTodayAfter() {
        return todayAfter;
    }

    public String getTables() {
        return tables;
    }

    public String getState() {
        return state;
    }
}
