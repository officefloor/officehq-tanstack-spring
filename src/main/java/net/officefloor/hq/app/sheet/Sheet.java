package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/** A sheet: everything else in the app is kept per sheet. */
@Entity
@Table(name = "sheet")
public class Sheet {

    @Id
    private String id;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's "today": every date decision and default date uses it, never the real clock. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** An archived sheet is still shown in full, and every change to it is refused. */
    @Column(name = "archived", nullable = false)
    private boolean archived;

    /** The number of the sheet's last bulk settle batch; 0 when there has been none. */
    @Column(name = "last_settle_batch", nullable = false, insertable = false, updatable = false)
    private int lastSettleBatch;

    protected Sheet() {}

    public Sheet(String id, String createdBy, Instant createdAt, LocalDate today) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.today = today;
    }

    public String getId() { return id; }
    public String getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public LocalDate getToday() { return today; }

    public boolean isArchived() { return archived; }
    public int getLastSettleBatch() { return lastSettleBatch; }

    public void setToday(LocalDate today) { this.today = today; }
    public void archive() { this.archived = true; }
}
