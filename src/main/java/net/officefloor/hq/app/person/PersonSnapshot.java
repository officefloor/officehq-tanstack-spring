package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A snapshot line of a person: written with each SNAPSHOT audit record when the sheet's today
 *  changes, the day being left and the person's due-total on it ("n/a" when they have no rate). */
@Entity
@Table(name = "person_snapshot")
public class PersonSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "snapshot_day", nullable = false)
    private LocalDate day;

    @Column(name = "due_total", nullable = false)
    private String dueTotal;

    /** The day the line was taken on: the sheet's new today when its today changed; null for a
     *  line written before this was kept. */
    @Column(name = "taken_on")
    private LocalDate takenOn;

    protected PersonSnapshot() {
    }

    public PersonSnapshot(String sheetId, Long personId, LocalDate day, String dueTotal) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.day = day;
        this.dueTotal = dueTotal;
    }

    public PersonSnapshot(String sheetId, Long personId, LocalDate day, String dueTotal, LocalDate takenOn) {
        this(sheetId, personId, day, dueTotal);
        this.takenOn = takenOn;
    }

    /** The day the line was taken on (its day when not kept). */
    public LocalDate getTakenOn() {
        return takenOn != null ? takenOn : day;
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

    public LocalDate getDay() {
        return day;
    }

    public String getDueTotal() {
        return dueTotal;
    }
}
