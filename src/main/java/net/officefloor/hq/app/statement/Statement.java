package net.officefloor.hq.app.statement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A statement taken for a person: their due-total then (none when it was n/a) and the sheet's today. */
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

    @Column(name = "due_total", precision = 14, scale = 2)
    private BigDecimal dueTotal;

    @Column(name = "stated_on", nullable = false)
    private LocalDate statedOn;

    /** The sheet's today when it was taken (its stated date unless taken as of an earlier one). */
    @Column(name = "taken_on")
    private LocalDate takenOn;

    @Column(name = "taken_by", nullable = false, length = 100)
    private String takenBy;

    @Column(name = "inherited", nullable = false)
    private boolean inherited;

    protected Statement() {}

    public Statement(String sheetId, Long personId, BigDecimal dueTotal, LocalDate statedOn, String takenBy) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.dueTotal = dueTotal;
        this.statedOn = statedOn;
        this.takenBy = takenBy;
        this.takenOn = statedOn;
    }

    /** A statement stated on {@code statedOn}, taken on {@code takenOn} (the sheet's today then). */
    public Statement(String sheetId, Long personId, BigDecimal dueTotal, LocalDate statedOn, LocalDate takenOn,
                     String takenBy) {
        this(sheetId, personId, dueTotal, statedOn, takenBy);
        if (takenOn != null) {
            this.takenOn = takenOn;
        }
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public Long getPersonId() { return personId; }

    public BigDecimal getDueTotal() { return dueTotal; }

    public LocalDate getStatedOn() { return statedOn; }

    /** The day it was taken: the sheet's today then (its stated date when not known). */
    public LocalDate getTakenOn() { return takenOn != null ? takenOn : statedOn; }

    public String getTakenBy() { return takenBy; }

    /** Whether it came to its person with a merge or a transfer, taken for the person merged into them. */
    public boolean isInherited() { return inherited; }

    /**
     * Goes, with a merge or a transfer, to the person {@code personId} on sheet {@code sheetId}. When
     * that person has statements of their own it is inherited (counted, never their last); otherwise
     * it keeps its standing, so the other's last statement becomes theirs.
     */
    public void inheritBy(String sheetId, Long personId, boolean receiverHasStatements) {
        this.sheetId = sheetId;
        this.personId = personId;
        if (receiverHasStatements) {
            this.inherited = true;
        }
    }
}
