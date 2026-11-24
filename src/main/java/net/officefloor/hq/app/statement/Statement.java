package net.officefloor.hq.app.statement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A statement taken for a person: their due-total then, how many claims counted, and the date. */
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

    /** The person's due-total when taken; none when it was n/a. */
    @Column(name = "due_total", precision = 14, scale = 2)
    private BigDecimal dueTotal;

    @Column(name = "claim_count", nullable = false)
    private int claimCount;

    @Column(name = "taken_by", nullable = false)
    private String takenBy;

    /** Carried to the person by a merge or a transfer: theirs to count, but not their own last one. */
    @Column(name = "carried", nullable = false)
    private boolean carried;

    protected Statement() {}

    public Statement(String sheetId, Long personId, LocalDate takenOn, BigDecimal dueTotal, int claimCount,
            String takenBy) {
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

    public boolean isCarried() { return carried; }

    /** Carries the statement to the person (on the sheet) that the person it was taken for joins. */
    public void carryTo(String sheetId, Long personId, boolean carried) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.carried = this.carried || carried;
    }

    /** The last of a person's statements (in the order taken): their own last one, else the last carried. */
    public static java.util.Optional<Statement> last(java.util.List<Statement> inOrder) {
        Statement own = null;
        Statement carried = null;
        for (Statement s : inOrder) {
            if (s.isCarried()) {
                carried = s;
            } else {
                own = s;
            }
        }
        return java.util.Optional.ofNullable(own != null ? own : carried);
    }
}
