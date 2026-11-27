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
import java.time.LocalDate;

/** A claim made by a person on a sheet: an amount (two decimals; negative for a correction), a date, a note and a status. */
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

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "claim_date", nullable = false)
    private LocalDate date;

    @Column(name = "note", nullable = false)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ClaimStatus status = ClaimStatus.DRAFT;

    /** The claim's number on its sheet, given when it is settled or approved; none before; a voided claim keeps it. */
    @Column(name = "claim_number")
    private String number;

    /** For a claim numbered within a period: the series it was numbered in (the period's name, or X for no period); else none. */
    @Column(name = "number_series")
    private String numberSeries;

    /** For a claim numbered within a period: its place in that series, counting from 1; else none. */
    @Column(name = "number_seq")
    private Long numberSeq;

    /** The due fixed when the claim was settled; none while unsettled, or when settled with no rate. */
    @Column(name = "settled_due", precision = 14, scale = 2)
    private BigDecimal settledDue;

    /** The user who opened the claim; none while it has never been opened. */
    @Column(name = "opened_by")
    private String openedBy;

    /** The user who last edited the claim; none while it has never been edited. */
    @Column(name = "edited_by")
    private String editedBy;

    /** Whether the claim is bound by its person's last statement. */
    @Column(name = "stated", nullable = false)
    private boolean stated;

    /** The due the claim was bound to by that statement, as it showed then (late charge and floor included); none when it had none (n/a) or is unbound. */
    @Column(name = "stated_due", precision = 14, scale = 2)
    private BigDecimal statedDue;

    /** For a correction (a negative amount): the number of the settled claim of the same person it corrects. */
    @Column(name = "corrects")
    private String corrects;

    /** The claim's due-by: fixed when the claim is created, the terms-th business day after its date
     * (skipping Saturdays, Sundays and the sheet's holidays then), by the terms in force on the day it was created
     * (the sheet's today then): its person's own, else their grade's on that day, else the sheet's. */
    @Column(name = "due_by", nullable = false)
    private LocalDate dueBy;

    /** The terms (business days) its due-by was fixed with; none for a claim restored without them. */
    @Column(name = "terms")
    private Integer terms;

    /** The claim's place in the list (newest first): given when added, and again when moved to another person. */
    @Column(name = "list_seq", nullable = false)
    private long listSeq;

    /** The claim's stamp from rate_claim_seq, taken when it was added: a forward-only rate applies to it only when stamped before it. */
    @Column(name = "added_seq", nullable = false)
    private long addedSeq;

    /** Whether a steward waived the claim's late charge: a waived claim bears none from then on. */
    @Column(name = "waived", nullable = false)
    private boolean waived;

    /** Whether the claim is held: a hold leaves it in every total. */
    @Column(name = "held", nullable = false)
    private boolean held;

    /** Whether a steward set the claim's due-by directly: such a due-by stays as set. */
    @Column(name = "due_by_set", nullable = false)
    private boolean dueBySet;

    /** The user a steward assigned the claim's review to; none when never assigned. */
    @Column(name = "review_assigned")
    private String reviewAssigned;

    /** The date the claim was deferred until (an OPEN claim, see {@link #isDeferredOn}); none when it was never deferred. */
    @Column(name = "deferred_until")
    private LocalDate deferredUntil;

    /** How many proofs the claim carries, raised by one at a time. */
    @Column(name = "proofs", nullable = false)
    private int proofs;

    /** How many of the claim's proofs are receipts. */
    @Column(name = "proofs_receipt", nullable = false)
    private int proofsReceipt;

    /** How many of the claim's proofs are photos. */
    @Column(name = "proofs_photo", nullable = false)
    private int proofsPhoto;

    /** For a claim split off another: the number of the claim it was split from; else none. */
    /** Whether the claim was added while the period its due-by falls in (its period) was soft-closed. */
    @Column(name = "late_entry", nullable = false)
    private boolean lateEntry;

    @Column(name = "split_from")
    private String splitFrom;

    /** The user whose open editor locks the claim for every other user; null while unlocked. */
    @Column(name = "locked_by")
    private String lockedBy;

    /** The number of the bulk settle that settled the claim (or sent it to PENDING); null otherwise. */
    @Column(name = "settle_batch")
    private Long settleBatch;

    public Long getSettleBatch() {
        return settleBatch;
    }

    public void setSettleBatch(Long settleBatch) {
        this.settleBatch = settleBatch;
    }

    /** The last sheet-today a reminder was written for the claim; none when never reminded. */
    @Column(name = "reminded_on")
    private LocalDate remindedOn;

    @Column(name = "escalated", nullable = false)
    private boolean escalated;

    /** The sheet's today when the claim last went to REVIEW; none when it never has. */
    @Column(name = "review_on")
    private LocalDate reviewOn;

    /** The sheet's today when the claim last went to PENDING; none when it never has. */
    @Column(name = "pending_on")
    private LocalDate pendingOn;

    /** The claim's external reference, unique on its sheet without regard to case; none when not given. */
    @Column(name = "ref")
    private String ref;

    /** The claim's tags: trimmed, lower-cased, without repeats, sorted and comma separated; none when not given. */
    @Column(name = "tags")
    private String tags;

    /** The reason the claim was voided with, when one was given. */
    @Column(name = "void_reason")
    private String voidReason;

    protected Claim() {
    }

    public Claim(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.date = date;
        this.note = note;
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

    /** Move the claim to another person, taking the place in the list given. */
    public void moveTo(Long personId, long listSeq) {
        this.personId = personId;
        this.listSeq = listSeq;
    }

    public long getListSeq() {
        return listSeq;
    }

    public void setListSeq(long listSeq) {
        this.listSeq = listSeq;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public LocalDate getDate() {
        return date;
    }

    public void setDate(LocalDate date) {
        this.date = date;
    }

    public LocalDate getDueBy() {
        return dueBy;
    }

    public void setDueBy(LocalDate dueBy) {
        this.dueBy = dueBy;
    }

    public Integer getTerms() {
        return terms;
    }

    public void setTerms(Integer terms) {
        this.terms = terms;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public ClaimStatus getStatus() {
        return status;
    }

    public void setStatus(ClaimStatus status) {
        this.status = status;
    }

    public String getNumber() {
        return number;
    }

    /** Give the claim its sheet-wide number. */
    public void setNumber(long number) {
        this.number = Long.toString(number);
        this.numberSeries = null;
        this.numberSeq = null;
    }

    /** Give the claim a sheet-wide number in its fiscal year: {@code <FY>-<n>}. */
    public void setNumber(String number) {
        this.number = number;
        this.numberSeries = null;
        this.numberSeq = null;
    }

    /** Give the claim its number within a series: {@code <series>-<seq>}. */
    public void setSeriesNumber(String series, long seq) {
        this.number = series + "-" + seq;
        this.numberSeries = series;
        this.numberSeq = seq;
    }

    /** The series it was numbered in (a period's name, or X); null for a sheet-wide number or none. */
    public String getNumberSeries() {
        return numberSeries;
    }

    /** Its place in its series; null for a sheet-wide number or none. */
    public Long getNumberSeq() {
        return numberSeq;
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

    public String getEditedBy() {
        return editedBy;
    }

    public void setEditedBy(String editedBy) {
        this.editedBy = editedBy;
    }

    public String getCorrects() {
        return corrects;
    }

    public void setCorrects(String corrects) {
        this.corrects = corrects;
    }

    /** Whether the claim is a correction: its amount is negative. */
    public boolean isCorrection() {
        return amount.signum() < 0;
    }

    public boolean isStated() {
        return stated;
    }

    public BigDecimal getStatedDue() {
        return statedDue;
    }

    /**
     * Whether its statement's figure holds the claim now: it is stated (a PENDING claim too, like any
     * other claim that counts).
     */
    public boolean isBound() {
        return stated;
    }

    /** Bind the claim to a figure (null: n/a), or unbind it when {@code stated} is false. */
    public void bind(boolean stated, BigDecimal statedDue) {
        this.stated = stated;
        this.statedDue = stated ? statedDue : null;
    }

    public int getProofs() {
        return proofs;
    }

    public int getProofsReceipt() {
        return proofsReceipt;
    }

    public int getProofsPhoto() {
        return proofsPhoto;
    }

    /** How many of the claim's proofs are of the kind (receipt or photo). */
    public int getProofsOf(String kind) {
        return switch (kind) {
            case "receipt" -> proofsReceipt;
            case "photo" -> proofsPhoto;
            default -> 0;
        };
    }

    /** Raise the claim's proofs count by one, a receipt. */
    public void addProof() {
        addProof("receipt");
    }

    /** Raise the claim's proofs count by one, of the kind given (receipt or photo). */
    public void addProof(String kind) {
        proofs++;
        if ("photo".equals(kind)) {
            proofsPhoto++;
        } else {
            proofsReceipt++;
        }
    }

    public boolean isWaived() {
        return waived;
    }

    public void setWaived(boolean waived) {
        this.waived = waived;
    }

    public boolean isHeld() {
        return held;
    }

    public void setHeld(boolean held) {
        this.held = held;
    }

    public boolean isDueBySet() {
        return dueBySet;
    }

    public void setDueBySet(boolean dueBySet) {
        this.dueBySet = dueBySet;
    }

    public String getReviewAssigned() {
        return reviewAssigned;
    }

    public void setReviewAssigned(String reviewAssigned) {
        this.reviewAssigned = reviewAssigned;
    }

    public LocalDate getDeferredUntil() {
        return deferredUntil;
    }

    public void setDeferredUntil(LocalDate deferredUntil) {
        this.deferredUntil = deferredUntil;
    }

    /**
     * Whether the claim is deferred on {@code today}: it was deferred until a date the sheet's today has not
     * yet reached, is OPEN (or, having been settled or put up for settling while a statement bound it, PENDING or
     * SETTLED), and no statement binds it. While bound it counts, can be overdue and be settled: the deferral
     * takes effect only once the binding ends (the statement is cancelled, or the next statement leaves it
     * unbound). From the deferral date on it is a claim like any other.
     */
    public boolean isDeferredOn(LocalDate today) {
        return (status == ClaimStatus.OPEN || status == ClaimStatus.PENDING || status == ClaimStatus.SETTLED)
                && !stated && deferredUntil != null && today != null && today.isBefore(deferredUntil);
    }

    public boolean isLateEntry() {
        return lateEntry;
    }

    public void setLateEntry(boolean lateEntry) {
        this.lateEntry = lateEntry;
    }

    public long getAddedSeq() {
        return addedSeq;
    }

    public void setAddedSeq(long addedSeq) {
        this.addedSeq = addedSeq;
    }

    public String getSplitFrom() {
        return splitFrom;
    }

    public void setSplitFrom(String splitFrom) {
        this.splitFrom = splitFrom;
    }

    public String getLockedBy() {
        return lockedBy;
    }

    public void setLockedBy(String lockedBy) {
        this.lockedBy = lockedBy;
    }

    public LocalDate getRemindedOn() {
        return remindedOn;
    }

    public LocalDate getReviewOn() {
        return reviewOn;
    }

    public void setReviewOn(LocalDate reviewOn) {
        this.reviewOn = reviewOn;
    }

    public LocalDate getPendingOn() {
        return pendingOn;
    }

    public void setPendingOn(LocalDate pendingOn) {
        this.pendingOn = pendingOn;
    }

    public boolean isEscalated() {
        return escalated;
    }

    public void setEscalated(boolean escalated) {
        this.escalated = escalated;
    }

    public void setRemindedOn(LocalDate remindedOn) {
        this.remindedOn = remindedOn;
    }

    public String getRef() {
        return ref;
    }

    public void setRef(String ref) {
        this.ref = ref;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }

    public String getVoidReason() {
        return voidReason;
    }

    public void setVoidReason(String voidReason) {
        this.voidReason = voidReason;
    }
}
