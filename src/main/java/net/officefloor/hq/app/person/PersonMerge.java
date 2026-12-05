package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * One merge of a person into another on a sheet: who was merged into whom, by whom and on which
 * sheet-today, whether it has been undone, and the merged person as they were (as JSON).
 */
@Entity
@Table(name = "person_merge")
public class PersonMerge {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "from_id", nullable = false)
    private Long fromId;

    @Column(name = "into_id", nullable = false)
    private Long intoId;

    @Column(name = "merged_by", nullable = false)
    private String mergedBy;

    @Column(name = "merged_on", nullable = false)
    private LocalDate mergedOn;

    @Column(name = "undone", nullable = false)
    private boolean undone;

    @Lob
    @Column(name = "merged", nullable = false)
    private String merged;

    protected PersonMerge() {
    }

    public PersonMerge(String sheetId, Long fromId, Long intoId, String mergedBy, LocalDate mergedOn, String merged) {
        this.sheetId = sheetId;
        this.fromId = fromId;
        this.intoId = intoId;
        this.mergedBy = mergedBy;
        this.mergedOn = mergedOn;
        this.merged = merged;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Long getFromId() {
        return fromId;
    }

    public Long getIntoId() {
        return intoId;
    }

    public String getMergedBy() {
        return mergedBy;
    }

    public LocalDate getMergedOn() {
        return mergedOn;
    }

    public boolean isUndone() {
        return undone;
    }

    public void undo() {
        this.undone = true;
    }

    public String getMerged() {
        return merged;
    }
}
