package net.officefloor.hq.app.statement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A statement taken of a person: their due-total then, how many claims counted, and the day. */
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

    /** The person's due-total when it was taken; none when it was n/a. */
    @Column(name = "due_total", precision = 19, scale = 2)
    private BigDecimal dueTotal;

    @Column(name = "claims", nullable = false)
    private int claims;

    /** The sheet's today when it was taken. */
    @Column(name = "taken_on", nullable = false)
    private LocalDate takenOn;

    /** The date the statement was taken as of (on or before {@link #takenOn}); none: taken now. */
    @Column(name = "as_of")
    private LocalDate asOf;

    /** Where it stands among its person's statements (the last is the highest); none: at its id. */
    @Column(name = "rank_at")
    private Long rankAt;

    protected Statement() {
    }

    public Statement(String sheetId, Long personId, BigDecimal dueTotal, int claims, LocalDate takenOn,
            LocalDate asOf) {
        this.asOf = asOf;
        this.sheetId = sheetId;
        this.personId = personId;
        this.dueTotal = dueTotal;
        this.claims = claims;
        this.takenOn = takenOn;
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

    public int getClaims() {
        return claims;
    }

    public LocalDate getTakenOn() {
        return takenOn;
    }

    public LocalDate getAsOf() {
        return asOf;
    }

    /** The statement's date: the date it was taken as of, else the sheet's today when it was taken. */
    public LocalDate getDate() {
        return asOf != null ? asOf : takenOn;
    }

    /** Where it stands among its person's statements: its rank, else its id. */
    public long getRank() {
        return rankAt != null ? rankAt : id;
    }

    /**
     * A copy of the statement for a person on a sheet (the same one, or another a person is
     * transferred to), standing at the given rank.
     */
    public Statement copyTo(String sheetId, Long personId, long rank) {
        Statement s = new Statement(sheetId, personId, dueTotal, claims, takenOn, asOf);
        s.rankAt = rank;
        return s;
    }
}
