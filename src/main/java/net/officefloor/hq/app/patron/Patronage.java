package net.officefloor.hq.app.patron;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One patron named by a person on a sheet: another person on the same sheet. */
@Entity
@Table(name = "person_patron")
public class Patronage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "patron_id", nullable = false)
    private Long patronId;

    protected Patronage() {
    }

    public Patronage(String sheetId, Long personId, Long patronId) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.patronId = patronId;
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

    public Long getPatronId() {
        return patronId;
    }

    /** Name another person as the one who names this patron (a merge moved the person). */
    public void movePerson(Long personId) {
        this.personId = personId;
    }

    /** Name another person as the patron (a merge moved the patron). */
    public void movePatron(Long patronId) {
        this.patronId = patronId;
    }
}
