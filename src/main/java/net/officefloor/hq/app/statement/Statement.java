package net.officefloor.hq.app.statement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A statement taken for a person: their due-total then, how many claims counted, and when. */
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

    /** The person's due-total when the statement was taken; null where it was unknown (n/a). */
    @Column(name = "due_total", precision = 14, scale = 2)
    private BigDecimal dueTotal;

    @Column(name = "claim_count", nullable = false)
    private int claimCount;

    /** The sheet's today when the statement was taken. */
    @Column(name = "taken_on", nullable = false)
    private LocalDate takenOn;

    @Column(name = "taken_by", nullable = false, length = 100)
    private String takenBy;

    /** The date the statement was taken as of; null when taken now. */
    @Column(name = "as_of")
    private LocalDate asOf;

    /** Whether the statement was carried to the person from one merged or transferred into them. */
    @Column(name = "carried", nullable = false)
    private boolean carried;

    protected Statement() {
    }

    /** A copy of the statement for a person on a sheet it is carried to by a merge or a transfer. */
    public Statement carryTo(String sheet, Long person) {
        Statement s = new Statement(sheet, person, dueTotal, claimCount, takenOn, takenBy, asOf);
        s.carried = true;
        return s;
    }

    public boolean isCarried() {
        return carried;
    }

    public Statement(String sheetId, Long personId, BigDecimal dueTotal, int claimCount, LocalDate takenOn,
            String takenBy) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.dueTotal = dueTotal;
        this.claimCount = claimCount;
        this.takenOn = takenOn;
        this.takenBy = takenBy;
    }

    public Statement(String sheetId, Long personId, BigDecimal dueTotal, int claimCount, LocalDate takenOn,
            String takenBy, LocalDate asOf) {
        this(sheetId, personId, dueTotal, claimCount, takenOn, takenBy);
        this.asOf = asOf;
    }

    public LocalDate getAsOf() {
        return asOf;
    }

    /** The statement's date: the date it was taken as of, else the sheet's today when it was taken. */
    public LocalDate getDate() {
        return asOf != null ? asOf : takenOn;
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

    public BigDecimal getDueTotal() {
        return dueTotal;
    }

    public int getClaimCount() {
        return claimCount;
    }

    public LocalDate getTakenOn() {
        return takenOn;
    }

    public String getTakenBy() {
        return takenBy;
    }
}
