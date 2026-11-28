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

/** A claim a person on a sheet has made: an amount, a date, a note and a status. */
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

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "claim_date", nullable = false)
    private LocalDate date;

    @Column(name = "note", nullable = false)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private ClaimStatus status = ClaimStatus.DRAFT;

    /** Given when the claim is opened; none while DRAFT, cleared when voided. */
    @Column(name = "claim_number")
    private Integer number;

    /** The due fixed when the claim was settled; null while not settled, or when settled without a rate. */
    @Column(name = "settled_due", precision = 14, scale = 2)
    private BigDecimal settledDue;

    /** The signed-in name that opened the claim; null while it has never been opened. */
    @Column(name = "opened_by", length = 200)
    private String openedBy;

    /** Whether the person's latest statement bound this claim to the figure it had then. */
    @Column(name = "stated", nullable = false)
    private boolean stated;

    /** The figure the claim was bound to by the latest statement; null when unbound, or when that figure was n/a. */
    @Column(name = "stated_due", precision = 14, scale = 2)
    private BigDecimal statedDue;

    /** A correction (a negative amount): the number of the SETTLED claim of the same person it corrects; else null. */
    @Column(name = "corrects")
    private Integer corrects;

    protected Claim() {}

    public Claim(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.date = date;
        this.note = note;
    }

    public Long getId() { return id; }
    public String getSheetId() { return sheetId; }
    public Long getPersonId() { return personId; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getDate() { return date; }
    public String getNote() { return note; }
    public ClaimStatus getStatus() { return status; }
    public Integer getNumber() { return number; }
    public BigDecimal getSettledDue() { return settledDue; }
    public String getOpenedBy() { return openedBy; }
    public boolean isStated() { return stated; }
    public BigDecimal getStatedDue() { return statedDue; }
    public Integer getCorrects() { return corrects; }
    public void setCorrects(Integer corrects) { this.corrects = corrects; }

    /** Whether the claim is a correction: its amount is negative. */
    public boolean isCorrection() { return amount.signum() < 0; }

    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public void setDate(LocalDate date) { this.date = date; }
    public void setNote(String note) { this.note = note; }
    public void setStatus(ClaimStatus status) { this.status = status; }
    public void setNumber(Integer number) { this.number = number; }
    public void setSettledDue(BigDecimal settledDue) { this.settledDue = settledDue; }
    public void setOpenedBy(String openedBy) { this.openedBy = openedBy; }

    /** Bind the claim to {@code due} (a statement counted it), or unbind it ({@code stated} false: live again). */
    public void bind(boolean stated, BigDecimal due) {
        this.stated = stated;
        this.statedDue = stated ? due : null;
    }
}
