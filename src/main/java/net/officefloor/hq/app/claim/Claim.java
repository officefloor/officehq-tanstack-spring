package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Generated;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A claim a person made on a sheet: an amount, a date and a note. */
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

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "claim_date", nullable = false)
    private LocalDate date;

    @Column(name = "note", nullable = false)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private ClaimStatus status = ClaimStatus.DRAFT;

    /** Given when the claim is opened; none for a draft, kept when the claim is voided. */
    @Column(name = "claim_number")
    private String number;

    /** The due fixed when the claim was settled; none otherwise (or when there was no rate). */
    @Column(name = "settled_due", precision = 19, scale = 2)
    private BigDecimal settledDue;

    /** Who opened the claim; none for a draft, kept when the claim is voided. */
    @Column(name = "opened_by", length = 100)
    private String openedBy;

    /** Who last edited the claim; none for a claim never edited. May not settle or approve it. */
    @Column(name = "edited_by", length = 100)
    private String editedBy;

    /** Bound by the person's last statement: shows and totals statedDue, whatever rates or grades do. */
    @Column(name = "stated", nullable = false)
    private boolean stated;

    /** The due figure bound at the last statement; none when it was n/a (or the claim is not stated). */
    @Column(name = "stated_due", precision = 19, scale = 2)
    private BigDecimal statedDue;

    /** The number of the SETTLED claim this one corrects; none unless the claim is a correction. */
    @Column(name = "corrects_number")
    private String corrects;

    /** Where the claim is listed, newest first (none: by its id); set when the claim moves to another person. */
    @Column(name = "list_rank")
    private Long listRank;

    /** The due-by, fixed when the claim was created: its date plus the terms in force on the day it was created (the sheet's today then). */
    @Column(name = "due_by")
    private LocalDate dueBy;

    /** The terms (business days) the due-by was fixed with (none only for a claim the store held from before). */
    @Column(name = "due_terms")
    private Integer dueTerms;

    /** Whether a steward set the due-by directly: it then stays as set (a holiday added later does not move it). */
    @Column(name = "due_by_set", nullable = false)
    private boolean dueBySet;

    /** The date the claim is deferred until (none: never deferred); deferred while the sheet's today is before it. */
    @Column(name = "deferred_until")
    private LocalDate deferredUntil;

    /** How many proofs the claim has (0 or more), raised by one at a time. */
    @Column(name = "proofs", nullable = false)
    private int proofs;

    /** How many of the claim's proofs are photos; the rest are receipts. */
    @Column(name = "proof_photos", nullable = false)
    private int proofPhotos;

    /** The number of the claim this one was split from; none unless it was split off another. */
    @Column(name = "split_from", length = 120)
    private String splitFrom;

    /** Whether the claim was added while the period its due-by falls in was soft-closed. */
    @Column(name = "late_entry", nullable = false)
    private boolean lateEntry;

    /** Who holds the claim's editor open (none: unlocked); no other user may open or save it meanwhile. */
    @Column(name = "locked_by", length = 100)
    private String lockedBy;

    /** The last day (the sheet's today then) a reminder was written for the claim; none if never reminded. */
    @Column(name = "reminded_on")
    private LocalDate remindedOn;

    /** Whether the claim has been escalated (ESCALATE written); at most once, ever. */
    @Column(name = "escalated", nullable = false)
    private boolean escalated;

    /** Whether a steward waived the claim's late charge (CLAIM_WAIVED written): it bears none from then on. */
    @Column(name = "waived", nullable = false)
    private boolean waived;

    /** Whether the claim is held (CLAIM_HELD written, CLAIM_RELEASED clears it): left out of live totals while open and unbound. */
    @Column(name = "held", nullable = false)
    private boolean held;

    /** The user a steward assigned the claim's review to (REVIEW_ASSIGNED written); none: not assigned. */
    @Column(name = "review_assigned", length = 100)
    private String reviewAssigned;

    /** The claim's external reference (none: no reference); unique on the sheet, without regard to case. */
    @Column(name = "ref", length = 120)
    private String ref;

    /** The reason the claim was voided with, chosen from the sheet's list (none: no reason given). */
    @Column(name = "void_reason", length = 200)
    private String voidReason;

    /** The claim's tags: lower-case, sorted, comma separated (none: no tags). */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** The bulk settle batch that settled the claim (or made it PENDING); none when settled one at a time. */
    @Column(name = "settle_batch")
    private Long settleBatch;

    /**
     * When the claim was added: a number that only grows across all sheets, given by the store as the
     * claim is first saved (a cloned claim is given its original's afterwards). A forward-only rate
     * applies to a claim only when this is above the rate's.
     */
    @Column(name = "added_seq", insertable = false, updatable = false)
    @Generated
    private Long addedSeq;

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

    /** When the claim was added (see the field); none until it is first saved. */
    public Long getAddedSeq() {
        return addedSeq;
    }

    /**
     * A copy of the claim for a person on another sheet: everything it carries but its number (given
     * there), its reference, any figure a statement bound, its editor lock and its settle batch.
     */
    public Claim copyTo(String sheetId, Long personId) {
        Claim c = new Claim(sheetId, personId, amount, date, note);
        c.status = status;
        c.settledDue = settledDue;
        c.openedBy = openedBy;
        c.editedBy = editedBy;
        c.corrects = corrects;
        c.dueBy = dueBy;
        c.dueTerms = dueTerms;
        c.dueBySet = dueBySet;
        c.deferredUntil = deferredUntil;
        c.proofs = proofs;
        c.proofPhotos = proofPhotos;
        c.splitFrom = splitFrom;
        c.lateEntry = lateEntry;
        c.remindedOn = remindedOn;
        c.escalated = escalated;
        c.waived = waived;
        c.held = held;
        c.reviewAssigned = reviewAssigned;
        c.voidReason = voidReason;
        c.tags = tags;
        return c;
    }

    /** A clone of the claim for a cloned sheet: as {@link #copyTo}, keeping its reference too. */
    public Claim cloneTo(String sheetId, Long personId) {
        Claim c = copyTo(sheetId, personId);
        c.ref = ref;
        return c;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Long getPersonId() {
        return personId;
    }

    /** Move the claim to another person, listed at the given rank (as their newest claim). */
    public void moveTo(Long personId, long listRank) {
        this.personId = personId;
        this.listRank = listRank;
    }

    /** Where the claim is listed, newest first: its list rank, else its id. */
    public long getListRank() {
        return listRank != null ? listRank : id;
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

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    /** The due-by fixed when the claim was created (none only for a claim the store held from before). */
    public LocalDate getDueBy() {
        return dueBy;
    }

    public void setDueBy(LocalDate dueBy) {
        this.dueBy = dueBy;
    }

    /** Whether a steward set the due-by directly (a holiday added later does not move it). */
    public boolean isDueBySet() {
        return dueBySet;
    }

    public void setDueBySet(boolean dueBySet) {
        this.dueBySet = dueBySet;
    }

    /** The terms (business days) the due-by was fixed with (none only for a claim the store held from before). */
    public Integer getDueTerms() {
        return dueTerms;
    }

    public void setDueTerms(Integer dueTerms) {
        this.dueTerms = dueTerms;
    }

    /**
     * The date that places the claim in a period: its due-by as fixed at creation (an edit, a re-date
     * or a move leaves it as it is); its date for a claim the store held from before with none.
     */
    public LocalDate getPeriodDate() {
        return dueBy != null ? dueBy : date;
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

    public void setNumber(String number) {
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

    /** A correction: a negative amount; its due has no floor and no late charge. */
    public boolean isCorrection() {
        return amount.signum() < 0;
    }

    public boolean isStated() {
        return stated;
    }

    /** Bound by the last statement now: stated (a PENDING claim too, like any claim that counts). */
    public boolean isBound() {
        return stated;
    }

    public BigDecimal getStatedDue() {
        return statedDue;
    }

    /** Bind the claim to a due figure (none: n/a). */
    public void bind(BigDecimal due) {
        this.stated = true;
        this.statedDue = due;
    }

    /** Leave the claim unbound: its due is live again. */
    public void unbind() {
        this.stated = false;
        this.statedDue = null;
    }

    public LocalDate getDeferredUntil() {
        return deferredUntil;
    }

    public void setDeferredUntil(LocalDate deferredUntil) {
        this.deferredUntil = deferredUntil;
    }

    /**
     * Whether the claim is deferred on a day: a claim that counts (OPEN, PENDING or SETTLED), deferred
     * until a date after it and bound by no statement. A deferred claim counts in no total, is not
     * overdue, cannot be settled and is left unbound by a statement. A deferral of a claim a statement
     * has bound takes effect only once the binding ends (the statement is cancelled, or the next one
     * leaves the claim unbound): while bound it stays in the totals and counts, and can be settled.
     */
    public boolean isDeferredOn(LocalDate today) {
        return status.counts() && !isBound() && deferredUntil != null && today != null
                && today.isBefore(deferredUntil);
    }

    public int getProofs() {
        return proofs;
    }

    /** How many of the claim's proofs are receipts. */
    public int getProofReceipts() {
        return proofs - proofPhotos;
    }

    /** How many of the claim's proofs are photos. */
    public int getProofPhotos() {
        return proofPhotos;
    }

    /** How many of the claim's proofs are of a kind (receipt or photo). */
    public int getProofsOfKind(String kind) {
        return PROOF_PHOTO.equals(kind) ? proofPhotos : PROOF_RECEIPT.equals(kind) ? getProofReceipts() : 0;
    }

    public static final String PROOF_RECEIPT = "receipt";
    public static final String PROOF_PHOTO = "photo";

    /** Raise the claim's proofs count by one, a proof of the kind given (receipt or photo; none: a receipt). */
    public void addProof(String kind) {
        proofs++;
        if (PROOF_PHOTO.equals(kind)) {
            proofPhotos++;
        }
    }

    public String getSplitFrom() {
        return splitFrom;
    }

    public void setSplitFrom(String splitFrom) {
        this.splitFrom = splitFrom;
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

    /** The user the claim's review is assigned to; none when not assigned. */
    public String getReviewAssigned() {
        return reviewAssigned;
    }

    public void setReviewAssigned(String reviewAssigned) {
        this.reviewAssigned = reviewAssigned;
    }

    public boolean isEscalated() {
        return escalated;
    }

    public void setEscalated(boolean escalated) {
        this.escalated = escalated;
    }

    public boolean isLateEntry() {
        return lateEntry;
    }

    public void setLateEntry(boolean lateEntry) {
        this.lateEntry = lateEntry;
    }

    public String getLockedBy() {
        return lockedBy;
    }

    public void setLockedBy(String lockedBy) {
        this.lockedBy = lockedBy;
    }

    /** Whether another user than {@code by} holds the claim's editor open. */
    public boolean isLockedAgainst(String by) {
        return lockedBy != null && !lockedBy.equals(by);
    }

    public LocalDate getRemindedOn() {
        return remindedOn;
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

    public Long getSettleBatch() {
        return settleBatch;
    }

    public void setSettleBatch(Long settleBatch) {
        this.settleBatch = settleBatch;
    }

    public String getVoidReason() {
        return voidReason;
    }

    public void setVoidReason(String voidReason) {
        this.voidReason = voidReason;
    }
}
