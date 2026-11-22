package net.officefloor.hq.app.rollup;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** One SNAPSHOT written for a person: the day being left and their due-total on it, as shown. */
@Entity
@Table(name = "person_snapshot_line")
public class SnapshotLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "day_left", nullable = false)
    private LocalDate dayLeft;

    @Column(name = "due_total", nullable = false)
    private String dueTotal;

    protected SnapshotLine() {
    }

    public SnapshotLine(String sheetId, Long personId, LocalDate dayLeft, String dueTotal) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.dayLeft = dayLeft;
        this.dueTotal = dueTotal;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Long getPersonId() {
        return personId;
    }

    public LocalDate getDayLeft() {
        return dayLeft;
    }

    public String getDueTotal() {
        return dueTotal;
    }

    /** As shown: {@code <the day being left> <due-total>}. */
    public String shown() {
        return dayLeft + " " + dueTotal;
    }
}
