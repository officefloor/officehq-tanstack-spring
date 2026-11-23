package net.officefloor.hq.app.statement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import net.officefloor.hq.app.history.HistoryListener;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A statement taken for a person: their due-total at that moment and the sheet's today then. */
@Entity
@EntityListeners(HistoryListener.class)
@Table(name = "statement")
public class Statement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    /** The person's due-total when taken; null when it was n/a. */
    @Column(name = "due_total", precision = 14, scale = 2)
    private BigDecimal dueTotal;

    @Column(name = "claim_count", nullable = false)
    private int claimCount;

    @Column(name = "stated_on", nullable = false)
    private LocalDate statedOn;

    @Column(name = "taken_by", nullable = false)
    private String takenBy;

    /** Came with a person merged into one who had their own statements: counted, never their last. */
    @Column(name = "absorbed", nullable = false)
    private boolean absorbed;

    protected Statement() {
    }

    public Statement(String sheetId, Long personId, BigDecimal dueTotal, int claimCount, LocalDate statedOn,
            String takenBy) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.dueTotal = dueTotal;
        this.claimCount = claimCount;
        this.statedOn = statedOn;
        this.takenBy = takenBy;
    }

    /** A copy of this statement for a person (on a sheet) it moves to; absorbed when that person
     *  already has statements of their own. */
    public Statement movedTo(String toSheet, Long toPerson, boolean absorbedThere) {
        Statement copy = new Statement(toSheet, toPerson, dueTotal, claimCount, statedOn, takenBy);
        copy.absorbed = absorbed || absorbedThere;
        return copy;
    }

    public boolean isAbsorbed() {
        return absorbed;
    }

    public Long getId() {
        return id;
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

    public LocalDate getStatedOn() {
        return statedOn;
    }
}
