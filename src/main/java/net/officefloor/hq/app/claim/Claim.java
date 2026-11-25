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

/** A claim made by a person on a sheet: an amount, a date, a note and a status. */
@Entity
@Table(name = "claim")
public class Claim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The id the claim was added with (a split carries its original's; a cloned sheet's copy keeps
     *  it): a forward-only rate applies to it only when this is above the rate's forward-after. */
    @Column(name = "added_seq")
    private Long addedSeq;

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

    /** The number the claim took when opened; none while a draft; a voided claim keeps it. */
    @Column(name = "claim_number")
    private String number;

    /** The due fixed when the claim was settled; none if not settled or its grade had no rate then. */
    @Column(name = "settled_due", precision = 14, scale = 2)
    private BigDecimal settledDue;

    /** The user who opened the claim; none while a draft. */
    @Column(name = "opened_by")
    private String openedBy;

    /** The user who last edited the claim; none if never edited. Like its opener, may not settle it. */
    @Column(name = "edited_by")
    private String editedBy;

    /** Whether the claim is bound by its person's last statement to the figure it had then. */
    @Column(name = "stated", nullable = false)
    private boolean stated;

    /** The due the claim was bound to by its person's last statement, as shown then (late charge and floor
     *  included); none if unbound or n/a then. */
    @Column(name = "stated_due", precision = 14, scale = 2)
    private BigDecimal statedDue;

    /** The number of the SETTLED claim of the same person this correction corrects; none unless the
     *  amount is negative. */
    @Column(name = "corrects_number")
    private String corrects;

    /** Where the claim is listed under its person: the sheet's claims are listed by this, newest
     *  (highest) first. Taken when added, and again when reassigned to another person. */
    @Column(name = "list_order", nullable = false)
    private Long listOrder;

    /** The claim's due-by: fixed when the claim is created (the terms-th business day after its
     *  date, by the terms in force on the day it is created - the sheet's today then - and the sheet's holidays then); it does not move when the terms or the date change later, but a holiday added on or before it re-fixes it (unless SETTLED or VOID). */
    @Column(name = "due_by", nullable = false)
    private LocalDate dueBy;

    /** Whether a steward set the due-by directly: it then stays as set (a holiday added later does
     *  not re-fix it). */
    @Column(name = "due_by_set", nullable = false)
    private boolean dueBySet;

    /** The terms (business days) the due-by was fixed with; a holiday added later re-fixes the
     *  due-by from the claim's date with these terms. */
    @Column(name = "terms", nullable = false)
    private int terms;

    /** The date an OPEN claim is deferred until; none if never deferred. */
    @Column(name = "deferred_until")
    private LocalDate deferredUntil;

    @Column(name = "deferred_on")
    private LocalDate deferredOn;

    /** How many proofs the claim has: raised by one at a time. */
    @Column(name = "proofs", nullable = false)
    private int proofs;

    /** How many of its proofs are photos; the rest are receipts (the kind when none is chosen). */
    @Column(name = "proof_photos", nullable = false)
    private int proofPhotos;

    /** The number of the claim this one was split off; none unless made by a split. */
    @Column(name = "split_from")
    private String splitFrom;

    /** The numbers the claim gave up when re-dated into another period, space-separated; none are
     *  ever taken again. */
    @Column(name = "former_numbers", nullable = false)
    private String formerNumbers = "";

    /** The user whose open editor holds the claim locked against other users' edits; none when
     *  unlocked. Released when that editor is saved or cancelled, or the sheet's today changes. */
    @Column(name = "locked_by")
    private String lockedBy;

    /** Whether the claim was added while the period its due-by falls in was soft-closed. */
    @Column(name = "late_entry", nullable = false)
    private boolean lateEntry;

    /** The sheet's today on which a reminder was last written for the claim; none if never. */
    @Column(name = "reminded_on")
    private LocalDate remindedOn;

    /** The sheet's today on which the claim last went to REVIEW (its review day); none if never. */
    @Column(name = "review_on")
    private LocalDate reviewOn;

    /** The sheet's today on which the claim last went to PENDING (its pending day); none if never. */
    @Column(name = "pending_on")
    private LocalDate pendingOn;

    /** The user a steward assigned the claim's review to; none if never assigned. */
    @Column(name = "review_assignee", length = 100)
    private String reviewAssignee;

    /** Whether the claim has been escalated (once per claim ever, see the sheet's escalate-after). */
    @Column(name = "escalated", nullable = false)
    private boolean escalated;

    /** Whether a steward has waived the claim's late charge: it bears none from then on, overdue or not. */
    @Column(name = "waived", nullable = false)
    private boolean waived;

    /** Whether the claim is held: while OPEN or PENDING and not bound by a statement, it counts in
     *  no live total, as a held person's claims do. */
    @Column(name = "held", nullable = false)
    private boolean held;

    /** The claim's external reference, trimmed; none when not given. Unique on the sheet, ignoring case. */
    @Column(name = "external_ref")
    private String ref;

    /** The claim's tags: lower-cased, without repeats, sorted and comma separated; '' when none. */
    @Column(name = "tags", nullable = false)
    private String tags = "";

    /** The reason the claim was voided with, from the sheet's list; none when voided without one. */
    @Column(name = "void_reason")
    private String voidReason;

    /** The number of the bulk settle batch that settled the claim (to SETTLED or PENDING); none when
     *  settled one at a time or never settled. */
    @Column(name = "settle_batch")
    private Long settleBatch;

    protected Claim() {}

    public Claim(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.date = date;
        this.note = note;
    }

    public Long getId() { return id; }

    /** The id the claim was added with (see {@link #addedSeq}); its id when none is recorded. */
    public Long getAddedSeq() { return addedSeq != null ? addedSeq : id; }

    public void setAddedSeq(Long addedSeq) { this.addedSeq = addedSeq; }

    public String getSheetId() { return sheetId; }

    public Long getPersonId() { return personId; }

    /** Moves the claim to another sheet (a person's transfer): its references to this sheet's
     *  numbering, settle batches and external references are left behind; a figure a statement bound
     *  it to is kept. */
    public void moveToSheet(String sheetId) {
        this.sheetId = sheetId;
        this.number = null;
        this.formerNumbers = "";
        this.lockedBy = null;
        this.settleBatch = null;
        this.ref = null;
    }

    public void setPersonId(Long personId) { this.personId = personId; }

    public Long getListOrder() { return listOrder; }

    public void setListOrder(Long listOrder) { this.listOrder = listOrder; }

    public BigDecimal getAmount() { return amount; }

    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public LocalDate getDate() { return date; }

    public void setDate(LocalDate date) { this.date = date; }

    public LocalDate getDueBy() { return dueBy; }

    public void setDueBy(LocalDate dueBy) { this.dueBy = dueBy; }

    public boolean isDueBySet() { return dueBySet; }

    public void setDueBySet(boolean dueBySet) { this.dueBySet = dueBySet; }

    public int getTerms() { return terms; }

    public void setTerms(int terms) { this.terms = terms; }

    public String getNote() { return note; }

    public void setNote(String note) { this.note = note; }

    public ClaimStatus getStatus() { return status; }

    public void setStatus(ClaimStatus status) { this.status = status; }

    public String getNumber() { return number; }

    public void setNumber(String number) { this.number = number; }

    public BigDecimal getSettledDue() { return settledDue; }

    public void setSettledDue(BigDecimal settledDue) { this.settledDue = settledDue; }

    public boolean isStated() { return stated; }

    public void setStated(boolean stated) { this.stated = stated; }

    public BigDecimal getStatedDue() { return statedDue; }

    public void setStatedDue(BigDecimal statedDue) { this.statedDue = statedDue; }

    public String getCorrects() { return corrects; }

    public void setCorrects(String corrects) { this.corrects = corrects; }

    /** Whether the claim is a correction: a negative amount, with no floor and no late charge. */
    public boolean isCorrection() { return amount.signum() < 0; }

    public LocalDate getDeferredUntil() { return deferredUntil; }

    /** Defers the claim until the date, on the sheet's today {@code deferredOn}. */
    public void setDeferredUntil(LocalDate deferredUntil, LocalDate deferredOn) {
        this.deferredUntil = deferredUntil;
        this.deferredOn = deferredOn;
    }

    /** The sheet's today when the claim was last deferred; none if never (or before this was kept). */
    public LocalDate getDeferredOn() { return deferredOn; }

    /** Whether the claim is deferred on {@code today}: OPEN, with a deferred-until date after today.
     *  A deferred claim counts in no total, is not overdue, cannot be settled and is left unbound by
     *  a statement; from its deferred-until date on it is an OPEN claim like any other.
     *  <p>A claim a statement has bound is never deferred while bound: deferring it then takes effect
     *  only once the binding ends (the statement is cancelled, or the next statement leaves it
     *  unbound). Until then it counts, can go overdue and can be settled (or sent PENDING); a claim
     *  so settled is deferred again once unbound, until its deferred-until date. */
    public boolean isDeferredOn(LocalDate today) {
        // Only an OPEN claim is deferred, and an unbound one cannot be settled before its date, so a
        // PENDING or SETTLED claim still before its deferred-until date was settled while bound.
        return !stated && status != null && status.counts()
                && deferredUntil != null && today != null && today.isBefore(deferredUntil);
    }

    public String getSplitFrom() { return splitFrom; }

    public void setSplitFrom(String splitFrom) { this.splitFrom = splitFrom; }

    public boolean isLateEntry() { return lateEntry; }

    public void setLateEntry(boolean lateEntry) { this.lateEntry = lateEntry; }

    public String getFormerNumbers() { return formerNumbers; }

    public String getLockedBy() { return lockedBy; }

    public void setLockedBy(String lockedBy) { this.lockedBy = lockedBy; }

    /** Records a number the claim gave up, so it is never taken again. */
    public void retireNumber(String number) {
        if (number != null) {
            formerNumbers = formerNumbers.isEmpty() ? number : formerNumbers + " " + number;
        }
    }

    public String getRef() { return ref; }

    public void setRef(String ref) { this.ref = ref; }

    public String getTags() { return tags; }

    public void setTags(String tags) { this.tags = tags == null ? "" : tags; }

    public String getVoidReason() { return voidReason; }

    public void setVoidReason(String voidReason) { this.voidReason = voidReason; }

    public LocalDate getRemindedOn() { return remindedOn; }

    public void setRemindedOn(LocalDate remindedOn) { this.remindedOn = remindedOn; }

    public LocalDate getReviewOn() { return reviewOn; }

    public void setReviewOn(LocalDate reviewOn) { this.reviewOn = reviewOn; }

    public LocalDate getPendingOn() { return pendingOn; }

    public void setPendingOn(LocalDate pendingOn) { this.pendingOn = pendingOn; }

    public String getReviewAssignee() { return reviewAssignee; }

    public void setReviewAssignee(String reviewAssignee) { this.reviewAssignee = reviewAssignee; }

    public boolean isEscalated() { return escalated; }

    public void setEscalated(boolean escalated) { this.escalated = escalated; }

    public boolean isWaived() { return waived; }

    public void setWaived(boolean waived) { this.waived = waived; }

    public boolean isHeld() { return held; }

    public void setHeld(boolean held) { this.held = held; }

    /** Whether the claim bears the late charge when overdue: OPEN or PENDING, and not waived. */
    public boolean bearsLateCharge() { return status.isOpen() && !waived; }

    public Long getSettleBatch() { return settleBatch; }

    public void setSettleBatch(Long settleBatch) { this.settleBatch = settleBatch; }

    public int getProofs() { return proofs; }

    public void setProofs(int proofs) { this.proofs = proofs; }

    public int getProofPhotos() { return proofPhotos; }

    public void setProofPhotos(int proofPhotos) { this.proofPhotos = proofPhotos; }

    /** How many of its proofs are receipts. */
    public int getProofReceipts() { return proofs - proofPhotos; }

    /** How many of its proofs are of the kind (receipt or photo). */
    public int proofsOfKind(String kind) {
        return switch (kind) {
            case "photo" -> proofPhotos;
            case "receipt" -> getProofReceipts();
            default -> 0;
        };
    }

    public String getOpenedBy() { return openedBy; }

    public void setOpenedBy(String openedBy) { this.openedBy = openedBy; }

    public String getEditedBy() { return editedBy; }

    public void setEditedBy(String editedBy) { this.editedBy = editedBy; }

    /** The date that decides how the claim's figures round: for a correction, the date of the claim
     *  of the same person it corrects (by number); else its own date. */
    public static LocalDate roundingDate(Claim claim, java.util.Collection<Claim> sheetClaims) {
        if (claim.getCorrects() != null) {
            for (Claim c : sheetClaims) {
                if (c.getPersonId().equals(claim.getPersonId()) && claim.getCorrects().equals(c.getNumber())) {
                    return c.getDate();
                }
            }
        }
        return claim.getDate();
    }
}
