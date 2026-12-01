package net.officefloor.hq.app.claims;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.people.Person;

/** A claim a person makes on a sheet: an amount (two decimals; negative only for a correction), a date and a note. */
@Entity
@Table(name = "claim")
public class Claim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "claim_date", nullable = false)
    private LocalDate date;

    @Column(name = "note", nullable = false)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ClaimStatus status = ClaimStatus.DRAFT;

    /** The sheet's number given when the claim was opened; none for a draft; a voided claim keeps the one it had. */
    @Column(name = "claim_number")
    private Long number;

    /** The due fixed when the claim was settled; null when not settled or settled with no rate (then live). */
    @Column(name = "settled_due", precision = 17, scale = 2)
    private BigDecimal settledDue;

    /** The user who opened the claim; null when it was never opened. */
    @Column(name = "opened_by")
    private String openedBy;

    /** Whether the person's last statement bound this claim (it counted then). */
    @Column(name = "stated", nullable = false)
    private boolean stated;

    /** The figure the claim was bound to by the last statement; null when unbound or n/a then. */
    @Column(name = "stated_due", precision = 17, scale = 2)
    private BigDecimal statedDue;

    /** For a correction (a negative amount): the number of the SETTLED claim it corrects; else null. */
    @Column(name = "corrects")
    private Long corrects;

    protected Claim() {
    }

    public Claim(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note) {
        this.sheetId = sheetId;
        this.personId = personId;
        set(amount, date, note);
    }

    public void set(BigDecimal amount, LocalDate date, String note) {
        this.amount = amount;
        this.date = date;
        this.note = note;
    }

    public Long getCorrects() {
        return corrects;
    }

    public void setCorrects(Long corrects) {
        this.corrects = corrects;
    }

    /** Whether the claim is a correction: its amount is negative. */
    public boolean isCorrection() {
        return amount != null && amount.signum() < 0;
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

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getDate() {
        return date;
    }

    public String getNote() {
        return note;
    }

    public ClaimStatus getStatus() {
        return status;
    }

    public void setStatus(ClaimStatus status) {
        this.status = status;
    }

    public Long getNumber() {
        return number;
    }

    public void setNumber(Long number) {
        this.number = number;
    }

    public BigDecimal getSettledDue() {
        return settledDue;
    }

    public void setSettledDue(BigDecimal settledDue) {
        this.settledDue = settledDue;
    }

    public String getOpenedBy() {
        return openedBy;
    }

    public void setOpenedBy(String openedBy) {
        this.openedBy = openedBy;
    }

    public boolean isStated() {
        return stated;
    }

    public BigDecimal getStatedDue() {
        return statedDue;
    }

    /** Binds the claim to the figure it has now (null: n/a). */
    public void bind(BigDecimal figure) {
        this.stated = true;
        this.statedDue = figure;
    }

    /** Leaves the claim unbound: its figure is live again. */
    public void unbind() {
        this.stated = false;
        this.statedDue = null;
    }

    /** Whether the claim counts toward every total: only OPEN and SETTLED claims do. */
    public boolean counts() {
        return status == ClaimStatus.OPEN || status == ClaimStatus.SETTLED;
    }

    /**
     * Whether the claim counts toward the live totals (claimed, due-total, the sheet's totals, an
     * open period's total): it counts, and it is not an OPEN claim of a person on hold.
     */
    public boolean countsLive(Person person) {
        return counts() && !(status == ClaimStatus.OPEN && person != null && person.isHeld());
    }
}
