package net.officefloor.hq.app.asof;

import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * The whole state of a sheet (every row kept for it, see {@link SheetState}) as it stood right
 * after a change taken on it, with the sheet's today then. Oldest first by id.
 */
@Entity
@Table(name = "sheet_snapshot")
public class SheetSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    /** The sheet's today when the state was recorded. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    @Lob
    @Basic(fetch = FetchType.LAZY)
    @Column(name = "state", nullable = false)
    private byte[] state;

    protected SheetSnapshot() {
    }

    public SheetSnapshot(String sheetId, LocalDate today, byte[] state) {
        this.sheetId = sheetId;
        this.today = today;
        this.state = state;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public LocalDate getToday() {
        return today;
    }

    public byte[] getState() {
        return state;
    }
}
