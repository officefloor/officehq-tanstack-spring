package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/** A claim made by a person on a sheet: an amount (two decimals; below 0.00 only for a correction), a date, a note and a status. */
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
    @Column(name = "status", nullable = false, length = 10)
    private ClaimStatus status = ClaimStatus.DRAFT;

    /** The sheet's number for this claim, given when it is opened; none while DRAFT; a VOID claim keeps the number it had. */
    @Column(name = "claim_number")
    private Long number;

    /** The due fixed when the claim was settled; null while unsettled, or when its grade had no rate then. */
    @Column(name = "settled_due", precision = 15, scale = 2)
    private BigDecimal settledDue;

    /** Who opened the claim; null until it is opened. */
    @Column(name = "opened_by", length = 100)
    private String openedBy;

    /** Whether the person's latest statement bound this claim to the figure it had then. */
    @Column(name = "stated", nullable = false)
    private boolean stated;

    /** The figure the latest statement bound this claim to; null when unbound, or when it was n/a. */
    @Column(name = "stated_due", precision = 15, scale = 2)
    private BigDecimal statedDue;

    /** The number of the SETTLED claim (same person) this one corrects; null unless it is a correction. */
    @Column(name = "corrects")
    private Long corrects;

    protected Claim() {
    }

    public Claim(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, Long corrects) {
        this.sheetId = sheetId;
        this.personId = personId;
        change(amount, date, note, corrects);
    }

    /** Set the claim's amount, date, note and the number it corrects (null: not a correction). */
    public void change(BigDecimal amount, LocalDate date, String note, Long corrects) {
        this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        this.date = date;
        this.note = note == null ? "" : note;
        this.corrects = corrects;
    }

    /** The number of the claim this one corrects; null unless it is a correction. */
    public Long getCorrects() {
        return corrects;
    }

    /** Whether this claim is a correction (a negative amount naming the claim it corrects): its due has no floor and no late charge. */
    public boolean isCorrection() {
        return corrects != null;
    }

    /** Move the claim to a new status; false (and no change) when that move is not allowed. */
    public boolean moveTo(ClaimStatus next) {
        if (!status.canBecome(next)) {
            return false;
        }
        status = next;
        return true;
    }

    /** Give the claim its number on the sheet. */
    public void number(long number) {
        this.number = number;
    }

    /** Record who opened the claim. */
    public void openedBy(String user) {
        this.openedBy = user;
    }

    public String getOpenedBy() {
        return openedBy;
    }

    /** Fix the claim's due as it is at settling (null when there is no rate to settle at). */
    public void fixDue(BigDecimal due) {
        this.settledDue = due;
    }

    /** Bind the claim to the figure it has at a statement (null: n/a). */
    public void bind(BigDecimal figure) {
        this.stated = true;
        this.statedDue = figure;
    }

    /** Leave the claim unbound (live again). */
    public void unbind() {
        this.stated = false;
        this.statedDue = null;
    }

    public boolean isStated() {
        return stated;
    }

    public BigDecimal getStatedDue() {
        return statedDue;
    }

    public BigDecimal getSettledDue() {
        return settledDue;
    }

    public Long getNumber() {
        return number;
    }

    public ClaimStatus getStatus() {
        return status;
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
}
