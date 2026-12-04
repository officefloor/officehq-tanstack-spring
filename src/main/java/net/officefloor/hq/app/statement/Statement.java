package net.officefloor.hq.app.statement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A statement taken for a person: their due-total then (two decimals, or n/a) and the sheet's today. */
@Entity
@Table(name = "statement")
public class Statement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "due_total", nullable = false, length = 20)
    private String dueTotal;

    @Column(name = "taken_on", nullable = false)
    private LocalDate takenOn;

    @Column(name = "claims", nullable = false)
    private int claims;

    @Column(name = "taken_by", nullable = false, length = 100)
    private String takenBy;

    protected Statement() {
    }

    public Statement(String sheetId, Long personId, String dueTotal, LocalDate takenOn, int claims, String takenBy) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.dueTotal = dueTotal;
        this.takenOn = takenOn;
        this.claims = claims;
        this.takenBy = takenBy;
    }

    /** A copy of the statement, as taken for a person on a sheet (it moved with a merge or a transfer). */
    public Statement copyFor(String sheetId, Long personId) {
        return new Statement(sheetId, personId, dueTotal, takenOn, claims, takenBy);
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

    public String getDueTotal() {
        return dueTotal;
    }

    public LocalDate getTakenOn() {
        return takenOn;
    }

    public int getClaims() {
        return claims;
    }

    public String getTakenBy() {
        return takenBy;
    }
}
