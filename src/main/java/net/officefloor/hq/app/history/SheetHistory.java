package net.officefloor.hq.app.history;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** The sheet's state (as JSON, see {@link SheetState}) as it stood at the end of one of its todays. */
@Entity
@Table(name = "sheet_history")
public class SheetHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    /** The sheet's today the state was the end of. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    @Lob
    @Column(name = "state", nullable = false)
    private String state;

    protected SheetHistory() {}

    public SheetHistory(String sheetId, LocalDate today, String state) {
        this.sheetId = sheetId;
        this.today = today;
        this.state = state;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public LocalDate getToday() { return today; }

    public String getState() { return state; }
}
