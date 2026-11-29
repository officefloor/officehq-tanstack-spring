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

    /** The date the statement was taken as of (on or before the sheet's today then); null: taken now. */
    @Column(name = "as_of")
    private LocalDate asOf;

    /** The statement's place in its person's list (oldest first, by place then id): 0 when taken; lower for those
     *  received from a person merged into theirs, so they come before the person's own. */
    @Column(name = "place", nullable = false)
    private long place;

    /** Left behind on the sheet its person was transferred from: not listed, kept so undoing that transfer brings it
     *  back. */
    @Column(name = "away", nullable = false)
    private boolean away;

    protected Statement() {}

    public Statement(String sheetId, Long personId, LocalDate takenOn, BigDecimal dueTotal, int claimCount, String takenBy) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.takenOn = takenOn;
        this.dueTotal = dueTotal;
        this.claimCount = claimCount;
        this.takenBy = takenBy;
    }

    public Statement(String sheetId, Long personId, LocalDate takenOn, BigDecimal dueTotal, int claimCount, String takenBy,
                     LocalDate asOf) {
        this(sheetId, personId, takenOn, dueTotal, claimCount, takenBy);
        this.asOf = asOf;
    }

    public Long getId() { return id; }
    public String getSheetId() { return sheetId; }
    public Long getPersonId() { return personId; }
    public LocalDate getTakenOn() { return takenOn; }
    public BigDecimal getDueTotal() { return dueTotal; }
    public int getClaimCount() { return claimCount; }
    public String getTakenBy() { return takenBy; }
    public LocalDate getAsOf() { return asOf; }
    public long getPlace() { return place; }
    public boolean isAway() { return away; }
    public void setAway(boolean away) { this.away = away; }

    /** Hand the statement to {@code personId} on {@code sheetId} (a merge, or a merge on arrival), at {@code place}. */
    public void moveTo(String sheetId, Long personId, long place) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.place = place;
    }
    /** The statement's date: the date it was taken as of, else the sheet's today when it was taken. */
    public LocalDate getStatementDate() { return asOf != null ? asOf : takenOn; }
}
