package net.officefloor.hq.app.statements;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A statement taken for a person: the sheet's today when taken, their due-total then (null: n/a) and how many of
 *  their claims counted then. */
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

    @Column(name = "taken_on", nullable = false)
    private LocalDate takenOn;

    @Column(name = "due_total", precision = 16, scale = 2)
    private BigDecimal dueTotal;

    @Column(name = "claim_count", nullable = false)
    private int claimCount;

    @Column(name = "taken_by", nullable = false, length = 200)
    private String takenBy;

    protected Statement() {}

    public Statement(String sheetId, Long personId, LocalDate takenOn, BigDecimal dueTotal, int claimCount, String takenBy) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.takenOn = takenOn;
        this.dueTotal = dueTotal;
        this.claimCount = claimCount;
        this.takenBy = takenBy;
    }

    public Long getId() { return id; }
    public String getSheetId() { return sheetId; }
    public Long getPersonId() { return personId; }
    public LocalDate getTakenOn() { return takenOn; }
    public BigDecimal getDueTotal() { return dueTotal; }
    public int getClaimCount() { return claimCount; }
    public String getTakenBy() { return takenBy; }
}
