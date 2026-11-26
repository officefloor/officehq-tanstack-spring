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
import net.officefloor.hq.app.person.Person;

/**
 * A claim a person on a sheet has made: an amount (two decimals), a date, a note and a status. A
 * negative amount is a correction: it names, by number, the settled claim of the same person it corrects.
 */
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

    /** The sheet's number for this claim (sheet-wide "7", or within its period "P1-2" / "X-1"), given when it is settled or approved; none while DRAFT, OPEN, PENDING or REVIEW (claims numbered when opened, before this, keep theirs). A voided claim keeps it (never given out again). */
    @Column(name = "claim_number")
    private String number;

    /** The due fixed when the claim was settled; none before then, or when the grade had no rate. */
    @Column(name = "settled_due", precision = 14, scale = 2)
    private BigDecimal settledDue;

    /** The user who opened the claim; none while DRAFT. */
    @Column(name = "opened_by", length = 100)
    private String openedBy;

    /** The user who last edited the claim; none until it is edited. */
    @Column(name = "edited_by", length = 100)
    private String editedBy;

    /** The number of the settle batch (bulk settle) that settled it; none when settled one at a time or not settled. */
    @Column(name = "settle_batch")
    private Integer settleBatch;

    /** Whether the person's last statement bound this claim to the figure it had then. */
    @Column(name = "stated", nullable = false)
    private boolean stated;

    /** The figure the claim was bound to by the person's last statement; none when it had none. */
    @Column(name = "stated_due", precision = 14, scale = 2)
    private BigDecimal statedDue;

    /** The number of the SETTLED claim of the same person this correction corrects; none unless a correction. */
    @Column(name = "corrects")
    private String corrects;

    /** Its due-by: fixed when it was created, from the terms in force on the day it was created (the sheet's today then). */
    @Column(name = "due_by", nullable = false)
    private LocalDate dueBy;

    /** The terms (business days) its due-by was fixed with: kept so the due-by can be worked out again; none once a steward sets the due-by directly (it then stays as set). */
    @Column(name = "terms")
    private Integer terms;

    /** Its place in the list, newest first: taken when added, and again when moved to another person. */
    @Column(name = "listed", nullable = false)
    private Long listed;

    /**
     * The number the claim was added under: one sequence for every claim, larger for a claim added
     * later, whichever path added it. Set by the store on insert. A forward-only rate applies only
     * to claims added after it was saved (see {@code Rate#appliesToClaim}).
     */
    @org.hibernate.annotations.Generated
    @Column(name = "added_seq", insertable = false, updatable = false)
    private Long addedSeq;

    /** The date the claim is deferred until (counting in nothing until the sheet's today reaches it); none when never deferred. */
    /** The user whose open editor locks the claim against everyone else's edits; none when unlocked. */
    @Column(name = "locked_by", length = 100)
    private String lockedBy;

    @Column(name = "deferred_until")
    private LocalDate deferredUntil;

    /**
     * Whether it was deferred while a statement bound it: the deferral takes effect only once the
     * binding ends, and then whatever its status (a claim settled while bound stays deferred).
     */
    @Column(name = "deferred_bound", nullable = false)
    private boolean deferredBound;

    /** The last sheet-today on which a reminder was written for the claim; none when never reminded. */
    @Column(name = "reminded")
    private LocalDate reminded;

    /** Whether the claim has been escalated (once per claim ever). */
    @Column(name = "escalated", nullable = false)
    private boolean escalated;

    /** The sheet's today on which the claim went to REVIEW; none when it never did. */
    @Column(name = "review_day")
    private LocalDate reviewDay;

    /** The sheet's today on which the claim last went to PENDING; none when it never did. */
    @Column(name = "pending_day")
    private LocalDate pendingDay;

    /** The user a steward assigned the claim's review to; none when never assigned. */
    @Column(name = "review_assigned")
    private String reviewAssigned;

    /** How many proofs the claim carries (0 when none was added). */
    @Column(name = "proofs", nullable = false)
    private int proofs;

    /** How many of its proofs are photos (the rest are receipts). */
    @Column(name = "photo_proofs", nullable = false)
    private int photoProofs;

    /** The number of the claim this one was split from; none unless it was split off another. */
    @Column(name = "split_from")
    private String splitFrom;

    /** Whether the claim was added while the period its date falls in was soft-closed. */
    @Column(name = "late_entry", nullable = false)
    private boolean lateEntry;

    /** The numbers the claim gave up when re-dated into another period, comma-separated; never given out again. None when it gave up none. */
    @Column(name = "former_numbers", length = 1000)
    private String formerNumbers;

    /** Its external reference: unique on the sheet without regard to case; none when not given. */
    @Column(name = "ref", length = 120)
    private String ref;

    /** Its tags: trimmed, lower-cased, repeats dropped, sorted and comma-separated; none when it has none. */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** The reason it was voided with, from the sheet's list; none when not VOID or voided without one. */
    @Column(name = "void_reason", length = 200)
    private String voidReason;

    /** Whether a steward waived its late charge: it bears none from then on. */
    @Column(name = "waived", nullable = false)
    private boolean waived;

    /** Whether the claim is held: shown and audited only; a held claim still counts in every total. */
    @Column(name = "held", nullable = false)
    private boolean held;

    protected Claim() {}

    public Claim(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.date = date;
        this.note = note;
    }

    /**
     * A copy of the claim for a person on another sheet: its amount, dates, note, status, frozen
     * figure, any figure a statement bound it to, terms, proofs, tags and who opened and edited it. It
     * has no number (the caller gives it the other sheet's next), no reference, no settle batch, no
     * former numbers, and names no claim it corrects or was split from; it is listed as {@code listed}.
     */
    public Claim copyFor(String toSheetId, Long toPersonId, long listed) {
        Claim c = new Claim(toSheetId, toPersonId, amount, date, note);
        c.status = status;
        c.settledDue = settledDue;
        c.stated = stated;
        c.statedDue = statedDue;
        c.openedBy = openedBy;
        c.editedBy = editedBy;
        c.dueBy = dueBy;
        c.terms = terms;
        c.listed = listed;
        c.deferredUntil = deferredUntil;
        c.deferredBound = deferredBound;
        c.reminded = reminded;
        c.escalated = escalated;
        c.reviewDay = reviewDay;
        c.pendingDay = pendingDay;
        c.reviewAssigned = reviewAssigned;
        c.proofs = proofs;
        c.photoProofs = photoProofs;
        c.lateEntry = lateEntry;
        c.tags = tags;
        c.voidReason = voidReason;
        c.waived = waived;
        c.held = held;
        return c;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public Long getPersonId() { return personId; }

    /** Moves the claim to another person, listed as {@code listed} (their newest). */
    public void moveTo(Long personId, long listed) {
        this.personId = personId;
        this.listed = listed;
    }

    public LocalDate getDueBy() { return dueBy; }

    public void setDueBy(LocalDate dueBy) { this.dueBy = dueBy; }

    public Integer getTerms() { return terms; }

    public void setTerms(Integer terms) { this.terms = terms; }

    public Long getListed() { return listed; }

    public Long getAddedSeq() { return addedSeq; }

    /** For a claim rebuilt as it stood (the as-of view): the number it was added under. */
    public void setAddedSeq(Long addedSeq) { this.addedSeq = addedSeq; }

    public void setListed(Long listed) { this.listed = listed; }

    public BigDecimal getAmount() { return amount; }

    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public LocalDate getDate() { return date; }

    public void setDate(LocalDate date) { this.date = date; }

    public String getNote() { return note; }

    public void setNote(String note) { this.note = note; }

    public ClaimStatus getStatus() { return status; }

    public void setStatus(ClaimStatus status) { this.status = status; }

    public String getNumber() { return number; }

    public void setNumber(String number) { this.number = number; }

    public BigDecimal getSettledDue() { return settledDue; }

    public void setSettledDue(BigDecimal settledDue) { this.settledDue = settledDue; }

    public String getOpenedBy() { return openedBy; }

    public void setOpenedBy(String openedBy) { this.openedBy = openedBy; }

    public String getEditedBy() { return editedBy; }

    public Integer getSettleBatch() { return settleBatch; }

    public void setSettleBatch(Integer settleBatch) { this.settleBatch = settleBatch; }

    public void setEditedBy(String editedBy) { this.editedBy = editedBy; }

    public String getCorrects() { return corrects; }

    public void setCorrects(String corrects) { this.corrects = corrects; }

    /** Whether this claim is a correction (a negative amount): its due has no floor and no late charge. */
    public boolean isCorrection() { return amount.signum() < 0; }

    public boolean isStated() { return stated; }

    public BigDecimal getStatedDue() { return statedDue; }

    /**
     * Whether the claim's due is held to its statement figure now: stated (a PENDING claim is bound
     * like any other claim that counts).
     */
    public boolean isBound() { return stated; }

    /**
     * Whether the claim counts toward its person's due figures: OPEN, PENDING or SETTLED, except an
     * open claim not bound by a statement whose person's retirement is reached, and
     * an open claim deferred past {@code today}.
     */
    public boolean countsFor(Person person, LocalDate today) {
        return countsAs(status, person, today);
    }

    /**
     * Whether the claim would count, by the live rules, had it the status {@code as} (a status it
     * had earlier, as its log records it); null (it did not exist yet) never counts. A hold, or its
     * person's retirement reached by {@code today}, excludes it only while it is open now as well.
     */
    public boolean countsAs(ClaimStatus as, Person person, LocalDate today) {
        if (as == null || !as.counts()) return false;
        if (deferredAs(as, today)) return false;
        boolean bound = stated;
        // A hold (the claim's own or its person's) no longer takes a claim out of any total; only a
        // retirement reached by today does: the person's open claims, unless bound, leave the live totals.
        return !(as.isOpen() && status.isOpen() && !bound && person.retiredOn(today));
    }

    /**
     * Whether the claim counts toward its person's claimed (and the claimed-total): as {@link #countsFor},
     * except that a hold (the claim's own or its person's) does not take it out; only the due figures
     * leave while it is held.
     */
    public boolean countsInClaimed(Person person, LocalDate today) {
        if (!status.counts()) return false;
        if (isDeferredOn(today)) return false;
        return !(status.isOpen() && !stated && person.retiredOn(today));
    }

    /** The numbers the claim gave up when re-dated into another period. */
    public java.util.List<String> getFormerNumbers() {
        return formerNumbers == null || formerNumbers.isEmpty() ? java.util.List.of() : java.util.List.of(formerNumbers.split(","));
    }

    /** Gives up its number for {@code next}: the old one is kept as a former number, never given out again. */
    public void renumber(String next) {
        if (number != null) {
            formerNumbers = formerNumbers == null || formerNumbers.isEmpty() ? number : formerNumbers + "," + number;
        }
        number = next;
    }

    public String getSplitFrom() { return splitFrom; }

    public boolean isLateEntry() { return lateEntry; }

    public void setLateEntry(boolean lateEntry) { this.lateEntry = lateEntry; }

    public void setSplitFrom(String splitFrom) { this.splitFrom = splitFrom; }

    public LocalDate getDeferredUntil() { return deferredUntil; }

    public int getProofs() { return proofs; }

    public LocalDate getReminded() { return reminded; }

    public void setReminded(LocalDate reminded) { this.reminded = reminded; }

    public boolean isEscalated() { return escalated; }

    public void setEscalated(boolean escalated) { this.escalated = escalated; }

    public LocalDate getReviewDay() { return reviewDay; }

    public void setReviewDay(LocalDate reviewDay) { this.reviewDay = reviewDay; }

    public LocalDate getPendingDay() { return pendingDay; }

    public void setPendingDay(LocalDate pendingDay) { this.pendingDay = pendingDay; }

    public String getReviewAssigned() { return reviewAssigned; }

    public void setReviewAssigned(String reviewAssigned) { this.reviewAssigned = reviewAssigned; }

    /** How many of its proofs are receipts. */
    public int getReceiptProofs() { return proofs - photoProofs; }

    /** How many of its proofs are photos. */
    public int getPhotoProofs() { return photoProofs; }

    /** How many of its proofs are of a kind (receipt or photo). */
    public int proofsOfKind(String kind) {
        return switch (kind) {
            case ProofKind.PHOTO -> photoProofs;
            case ProofKind.RECEIPT -> getReceiptProofs();
            default -> 0;
        };
    }

    /** Raises the proofs count by one, a proof of the kind given (receipt or photo). */
    public void addProof(String kind) {
        proofs++;
        if (ProofKind.PHOTO.equals(kind)) photoProofs++;
    }

    public void setDeferredUntil(LocalDate deferredUntil) { this.deferredUntil = deferredUntil; }

    /**
     * Whether the claim is deferred on {@code today}: open, with a deferred-until date after today.
     * From that date on it is an open claim like any other.
     */
    public boolean isDeferredOn(LocalDate today) {
        return deferredAs(status, today);
    }

    /**
     * Whether the claim, had it the status {@code as}, is deferred on {@code today}: its deferred-until
     * date is after today and no statement binds it (a bound claim's deferral waits for the binding to
     * end); open, or (deferred while bound) any status that counts.
     */
    private boolean deferredAs(ClaimStatus as, LocalDate today) {
        if (as == null || deferredUntil == null || today == null || !today.isBefore(deferredUntil) || stated) return false;
        return as.isOpen() || (deferredBound && as.counts());
    }

    /** Whether it was deferred while a statement bound it. */
    public boolean isDeferredBound() { return deferredBound; }

    /** Defers it until {@code until}; {@code whileBound} when a statement binds it now. */
    public void defer(LocalDate until, boolean whileBound) {
        this.deferredUntil = until;
        this.deferredBound = whileBound;
    }

    public void setDeferredBound(boolean deferredBound) { this.deferredBound = deferredBound; }

    /** Binds the claim to {@code figure} (which may be none) until the person's next statement. */
    public void bind(BigDecimal figure) {
        this.stated = true;
        this.statedDue = figure;
    }

    /** Leaves the claim unbound: its due is live again. */
    public void unbind() {
        this.stated = false;
        this.statedDue = null;
    }

    public String getRef() { return ref; }

    public void setRef(String ref) { this.ref = ref; }

    /** Its tags, sorted; empty when it has none. */
    public java.util.List<String> getTags() {
        return tags == null || tags.isEmpty() ? java.util.List.of() : java.util.List.of(tags.split(","));
    }

    /** Sets its tags, already cleaned ({@link ClaimService#cleanTags}); empty is none. */
    public void setTags(java.util.List<String> tags) {
        this.tags = tags == null || tags.isEmpty() ? null : String.join(",", tags);
    }

    public String getVoidReason() { return voidReason; }

    public void setVoidReason(String voidReason) { this.voidReason = voidReason; }

    public boolean isWaived() { return waived; }

    public void setWaived(boolean waived) { this.waived = waived; }

    public boolean isHeld() { return held; }

    public void setHeld(boolean held) { this.held = held; }

    public String getLockedBy() { return lockedBy; }

    /** Whether another user than {@code user} has the claim's editor open. */
    public boolean isLockedAgainst(String user) { return lockedBy != null && !lockedBy.equals(user); }

    public void setLockedBy(String lockedBy) { this.lockedBy = lockedBy; }
}
