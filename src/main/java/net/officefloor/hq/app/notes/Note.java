package net.officefloor.hq.app.notes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A note on a sheet: its text, who added it and the sheet's today when it was added. */
@Entity
@Table(name = "sheet_note")
public class Note {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "note_day", nullable = false)
    private LocalDate day;

    @Column(name = "added_by", nullable = false)
    private String addedBy;

    @Column(name = "note_text", nullable = false)
    private String text;

    protected Note() {
    }

    public Note(String sheetId, LocalDate day, String addedBy, String text) {
        this.sheetId = sheetId;
        this.day = day;
        this.addedBy = addedBy;
        this.text = text;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public LocalDate getDay() {
        return day;
    }

    public String getAddedBy() {
        return addedBy;
    }

    public String getText() {
        return text;
    }
}
