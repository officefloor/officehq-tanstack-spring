package net.officefloor.hq.app.statement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A statement taken for a person: their due-total then (null when n/a), how many claims counted, and when. */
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

    @Column(name = "due_total", precision = 19, scale = 2)
    private BigDecimal dueTotal;

    @Column(name = "claim_count", nullable = false)
    private int claimCount;

    /** The sheet's today when the statement was taken. */
    @Column(name = "taken_on", nullable = false)
    private LocalDate takenOn;

    @Column(name = "taken_by", nullable = false, length = 200)
    private String takenBy;

    /** The date the statement was taken as of (null: taken now, as of its taken-on date). */
    @Column(name = "as_of")
    private LocalDate asOf;

    /** The statement's place among its person's statements: the last is the highest. */
    @Column(name = "list_order", nullable = false)
    private Long listOrder;

    protected Statement() {
    }

    public Statement(String sheetId, Long personId, BigDecimal dueTotal, int claimCount, LocalDate takenOn,
            String takenBy, LocalDate asOf, Long listOrder) {
        this.listOrder = listOrder;
        this.asOf = asOf;
        this.sheetId = sheetId;
        this.personId = personId;
        this.dueTotal = dueTotal;
        this.claimCount = claimCount;
        this.takenOn = takenOn;
        this.takenBy = takenBy;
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

    public LocalDate getAsOf() {
        return asOf;
    }

    /** The date the statement states the person as of: its as-of date, else the day it was taken. */
    public LocalDate getStatementDate() {
        return asOf != null ? asOf : takenOn;
    }

    public String getTakenBy() {
        return takenBy;
    }

    public Long getListOrder() {
        return listOrder;
    }

    /** Carry the statement to the person another was merged into (or arrived as), on their sheet, at the
     *  place given among that person's statements. */
    public void carryTo(String sheetId, Long personId, Long listOrder) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.listOrder = listOrder;
    }
}
