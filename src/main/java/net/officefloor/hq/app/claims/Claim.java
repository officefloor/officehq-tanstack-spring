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

    /** The sheet-wide number given when the claim was opened while numbering was sheet-wide; none while DRAFT, or
     *  when it was numbered within a period. */
    @Column(name = "claim_number")
    private Integer sheetNumber;

    /** The number shown, given when the claim is settled (or approved) and kept (voided too): the sheet-wide number, or
     *  {@code <period name>-<n>} / {@code X-<n>} when numbered within a period. None before settlement. */
    @Column(name = "number_label")
    private String number;

    /** When numbered within a period: the sequence it was numbered in ({@code P<period id>}, or {@code X} for no
     *  period) and its place in it; otherwise null. */
    @Column(name = "number_seq")
    private String numberSeq;

    @Column(name = "number_in_seq")
    private Integer numberInSeq;

    /** The due fixed when the claim was settled; null while not settled, or when settled without a rate. */
    @Column(name = "settled_due", precision = 14, scale = 2)
    private BigDecimal settledDue;

    /** The signed-in name that opened the claim; null while it has never been opened. */
    @Column(name = "opened_by", length = 200)
    private String openedBy;

    /** The signed-in name that last edited the claim; null while it has never been edited. */
    @Column(name = "edited_by", length = 200)
    private String editedBy;

    /** Whether the person's latest statement bound this claim to the figure it had then. */
    @Column(name = "stated", nullable = false)
    private boolean stated;

    /** The figure the claim was bound to by the latest statement; null when unbound, or when that figure was n/a. */
    @Column(name = "stated_due", precision = 14, scale = 2)
    private BigDecimal statedDue;

    /** A correction (a negative amount): the number of the SETTLED claim of the same person it corrects; else null. */
    @Column(name = "corrects")
    private String corrects;

    /** The claim's place in the list (newest first, by this key): given by the store when the claim is added, and
     *  taken anew when the claim is moved to another person. */
    @Column(name = "listed", insertable = false)
    private Long listed;

    /** The date the claim is due by: fixed when it was created (the terms in force on that day, the sheet's today then, counted in business days after its date). */
    @Column(name = "due_by", nullable = false)
    private LocalDate dueBy;

    /** The terms the due-by was fixed with: the business days after the claim's date. */
    @Column(name = "terms", nullable = false)
    private int terms;

    /** The date the claim is deferred until (set while OPEN); null when never deferred. */
    @Column(name = "deferred_until")
    private LocalDate deferredUntil;

    /** The last day (the sheet's today then) a reminder was written for the claim; null when never reminded. */
    @Column(name = "reminded_on")
    private LocalDate remindedOn;

    /** The day (the sheet's today then) the claim last went to REVIEW; null when never in review. */
    @Column(name = "review_on")
    private LocalDate reviewOn;

    /** The day (the sheet's today then) the claim last went to PENDING; null when never pending. */
    @Column(name = "pending_on")
    private LocalDate pendingOn;

    /** The user name a steward assigned the claim's review to (trimmed); null when never assigned. */
    @Column(name = "review_assigned", length = 200)
    private String reviewAssigned;

    /** Whether the claim has ever been escalated (a reminder at least the escalation gap after the one before). */
    @Column(name = "escalated", nullable = false)
    private boolean escalated;

    /** How many proofs the claim carries: raised by one at a time while it is DRAFT, OPEN or PENDING. */
    @Column(name = "proofs", nullable = false)
    private int proofs;

    /** How many of its proofs are receipts. */
    @Column(name = "proofs_receipt", nullable = false)
    private int proofsReceipt;

    /** How many of its proofs are photos. */
    @Column(name = "proofs_photo", nullable = false)
    private int proofsPhoto;

    /** Its place in the order claims are added and forward-only rates saved (see {@code Rate#appliesTo}): taken when
     *  the claim is added; a claim split off another keeps the place of the claim it was split from. */
    @Column(name = "added_seq", nullable = false)
    private long addedSeq;

    /** A claim split off another: the number of the claim it was split from; else null. */
    @Column(name = "split_from")
    private String splitFrom;

    /** Who holds the claim's edit lock (its editor is open for them); null when unlocked. */
    @Column(name = "locked_by", length = 200)
    private String lockedBy;

    /** The sheet's today when the lock was taken: the lock holds only while today is still that date. */
    @Column(name = "locked_on")
    private LocalDate lockedOn;

    /** Added while the period its due-by falls in was soft-closed. */
    @Column(name = "late_entry", nullable = false)
    private boolean lateEntry;

    /** The claim's external reference (trimmed); null when none. Used at most once on a sheet, ignoring case. */
    @Column(name = "ext_ref", length = 200)
    private String ref;

    /** The reference lower-cased, the key it is kept unique on within the sheet; null when none. */
    @Column(name = "ext_ref_key", length = 200)
    private String refKey;

    /** The people the claim is shared with and their shares, in the order they were added. */
    @jakarta.persistence.ElementCollection(fetch = jakarta.persistence.FetchType.EAGER)
    @jakarta.persistence.CollectionTable(name = "claim_share", joinColumns = @jakarta.persistence.JoinColumn(name = "claim_id"))
    @jakarta.persistence.OrderColumn(name = "position")
    private java.util.List<ClaimShare> shares = new java.util.ArrayList<>();

    /** The claim's tags: trimmed, lower-cased, repeats dropped, sorted and joined by commas; empty when none. */
    @Column(name = "tags", nullable = false, length = 1000)
    private String tags = "";

    /** The reason it was voided with, from the sheet's list; null when none was given. */
    @Column(name = "void_reason", length = 200)
    private String voidReason;

    /** The bulk settle batch that settled the claim (to SETTLED or PENDING); null when settled one at a time, or never. */
    @Column(name = "settle_batch")
    private Integer settleBatch;

    /** Whether a steward waived the claim's late charge: from then on it bears none. */
    @Column(name = "waived", nullable = false)
    private boolean waived;

    /** Whether the claim is held (a marker only: it still counts in every total). */
    @Column(name = "held", nullable = false)
    private boolean held;

    /** Whether a steward set the claim's due-by directly: it stays as set (a holiday added later does not move it). */
    @Column(name = "due_by_set", nullable = false)
    private boolean dueBySet;

    protected Claim() {}

    public Claim(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, LocalDate dueBy) {
        this.dueBy = dueBy;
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
    public LocalDate getDueBy() { return dueBy; }
    public int getTerms() { return terms; }

    /** Fix the claim's due-by with {@code terms} business days after its date. */
    public void fixDueBy(LocalDate dueBy, int terms) {
        this.dueBy = dueBy;
        this.terms = terms;
    }

    /** A steward sets the claim's due-by directly: it stays as set from then on. */
    public void setDueByDirectly(LocalDate dueBy) {
        this.dueBy = dueBy;
        this.dueBySet = true;
    }
    public boolean isDueBySet() { return dueBySet; }
    public String getNote() { return note; }
    public ClaimStatus getStatus() { return status; }
    public String getNumber() { return number; }
    public Integer getSheetNumber() { return sheetNumber; }
    public BigDecimal getSettledDue() { return settledDue; }
    public String getOpenedBy() { return openedBy; }
    public String getEditedBy() { return editedBy; }
    public boolean isStated() { return stated; }
    public BigDecimal getStatedDue() { return statedDue; }
    public String getCorrects() { return corrects; }
    public LocalDate getDeferredUntil() { return deferredUntil; }
    public int getProofs() { return proofs; }

    /** How many of the claim's proofs are of {@code kind}. */
    public int proofsOf(ProofKind kind) {
        return kind == ProofKind.PHOTO ? proofsPhoto : proofsReceipt;
    }
    public LocalDate getRemindedOn() { return remindedOn; }
    public void setRemindedOn(LocalDate remindedOn) { this.remindedOn = remindedOn; }
    public LocalDate getReviewOn() { return reviewOn; }
    public void setReviewOn(LocalDate reviewOn) { this.reviewOn = reviewOn; }
    public LocalDate getPendingOn() { return pendingOn; }
    public void setPendingOn(LocalDate pendingOn) { this.pendingOn = pendingOn; }
    public String getReviewAssigned() { return reviewAssigned; }
    public void setReviewAssigned(String reviewAssigned) { this.reviewAssigned = reviewAssigned; }
    public boolean isEscalated() { return escalated; }
    public void setEscalated(boolean escalated) { this.escalated = escalated; }
    public boolean isWaived() { return waived; }
    public void setWaived(boolean waived) { this.waived = waived; }
    public boolean isHeld() { return held; }
    public void setHeld(boolean held) { this.held = held; }
    public boolean isLateEntry() { return lateEntry; }
    public void setLateEntry(boolean lateEntry) { this.lateEntry = lateEntry; }
    public String getNumberSeq() { return numberSeq; }
    public Integer getNumberInSeq() { return numberInSeq; }
    public String getSplitFrom() { return splitFrom; }

    public long getAddedSeq() { return addedSeq; }

    public void setAddedSeq(long addedSeq) { this.addedSeq = addedSeq; }
    public void setSplitFrom(String splitFrom) { this.splitFrom = splitFrom; }
    public String getRef() { return ref; }
    public String getVoidReason() { return voidReason; }
    public void setVoidReason(String voidReason) { this.voidReason = voidReason; }
    public Integer getSettleBatch() { return settleBatch; }
    public void setSettleBatch(Integer settleBatch) { this.settleBatch = settleBatch; }

    /** The claim's tags, sorted; empty when none. */
    public java.util.List<String> getTags() {
        return tags == null || tags.isEmpty() ? java.util.List.of() : java.util.List.of(tags.split(","));
    }

    /** Give the claim {@code tags} (already normalised and sorted). */
    public void setTags(java.util.List<String> tags) { this.tags = String.join(",", tags); }

    /** Give the claim the external reference {@code ref} (already trimmed; null: none). */
    public void setRef(String ref) {
        this.ref = ref;
        this.refKey = keyOf(ref);
    }

    /** The key a reference is compared by: lower-cased, ignoring the locale; null for none. */
    public static String keyOf(String ref) {
        return ref == null ? null : ref.toLowerCase(java.util.Locale.ROOT);
    }

    /** Raise the claim's proofs count, and its count of {@code kind}, by one. */
    public void addProof(ProofKind kind) {
        this.proofs++;
        if (kind == ProofKind.PHOTO) this.proofsPhoto++;
        else this.proofsReceipt++;
    }
    public void setDeferredUntil(LocalDate deferredUntil) { this.deferredUntil = deferredUntil; }

    /** Whether the claim is deferred on {@code today}: deferred until a date after it, bound by no statement, and in a
     *  status that counts (OPEN; or PENDING or SETTLED, when it moved on while a statement bound it). A deferral of a
     *  bound claim takes effect only once the binding ends: the statement is cancelled, or the next one leaves it unbound. */
    public boolean deferredOn(LocalDate today) {
        return status.counts() && !stated && deferredUntil != null && today.isBefore(deferredUntil);
    }
    public void setCorrects(String corrects) { this.corrects = corrects; }

    /** Whether the claim is a correction: its amount is negative. */
    public boolean isCorrection() { return amount.signum() < 0; }

    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public void setDate(LocalDate date) { this.date = date; }
    public void setNote(String note) { this.note = note; }
    public void setStatus(ClaimStatus status) { this.status = status; }
    /** Number the claim with the sheet-wide number {@code n}. */
    public void numberSheetWide(int n) {
        this.sheetNumber = n;
        this.number = String.valueOf(n);
        this.numberSeq = null;
        this.numberInSeq = null;
    }

    /** Number the claim {@code n} in the sequence {@code seq}, shown as {@code label}. */
    public void numberInSequence(String seq, int n, String label) {
        this.sheetNumber = null;
        this.number = label;
        this.numberSeq = seq;
        this.numberInSeq = n;
    }
    /** Move the claim to another person, listed as their newest claim ({@code listed}); it loses any figure a
     *  statement bound it to (live again until its new person's next statement). */
    public void reassign(Long personId, long listed) {
        this.personId = personId;
        this.listed = listed;
        bind(false, null);
    }

    /** Move the claim, as its person is merged into another, to that person, listed as their newest claim
     *  ({@code listed}); it keeps any figure a statement bound it to. */
    public void mergeInto(Long personId, long listed) {
        this.personId = personId;
        this.listed = listed;
    }

    /** Give the claim back, as the merge that moved it is undone, to the person it came from; it keeps its place in
     *  the list, its number, status and any figure a statement bound it to. */
    public void unmergeTo(Long personId) {
        this.personId = personId;
    }

    /** Move the claim, as its person is transferred, to {@code sheetId}: it loses its number (given anew there), its
     *  reference, its settle batch and its edit lock; it keeps any figure a statement bound it to. */
    public void transferTo(String sheetId) {
        this.sheetId = sheetId;
        this.sheetNumber = null;
        this.number = null;
        this.numberSeq = null;
        this.numberInSeq = null;
        this.settleBatch = null;
        setRef(null);
        unlock();
    }

    public void setSettledDue(BigDecimal settledDue) { this.settledDue = settledDue; }
    public void setOpenedBy(String openedBy) { this.openedBy = openedBy; }
    public void setEditedBy(String editedBy) { this.editedBy = editedBy; }
    /** Whether {@code user} opened or last edited the claim, and so may not settle or approve it (four eyes). */
    public boolean openedOrEditedBy(String user) { return user.equals(openedBy) || user.equals(editedBy); }

    /** Bind the claim to {@code due} (a statement counted it), or unbind it ({@code stated} false: live again). */
    public void bind(boolean stated, BigDecimal due) {
        this.stated = stated;
        this.statedDue = stated ? due : null;
    }

    /** Who holds the edit lock on {@code today}: null when unlocked, or locked on another today. */
    public String lockedByOn(LocalDate today) {
        return lockedBy != null && today.equals(lockedOn) ? lockedBy : null;
    }

    /** Lock the claim for {@code user}'s editor on {@code today}. */
    public void lock(String user, LocalDate today) {
        this.lockedBy = user;
        this.lockedOn = today;
    }

    /** Release the edit lock. */
    public void unlock() {
        this.lockedBy = null;
        this.lockedOn = null;
    }

    /** The people the claim is shared with and their shares, in the order they were added. */
    public java.util.List<ClaimShare> getShares() { return java.util.Collections.unmodifiableList(shares); }

    /** Share the claim with another person. */
    public void addShare(ClaimShare share) { shares.add(share); }

    /** The shares' percents added up (0.00 with none). */
    public BigDecimal sharedPct() {
        return shares.stream().map(ClaimShare::getShare).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    /** The holders' parts of a due added up (0.00 with none). */
    public BigDecimal sharedPartOf(BigDecimal due) {
        return shares.stream().map(s -> s.partOf(due)).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    /** The part of a due {@code personId} has of this claim: the due less the holders' parts for its own person, a
     *  holder's part for a holder, else null (none). */
    public BigDecimal partFor(Long personId, BigDecimal due) {
        if (due == null) return null;
        if (personId.equals(this.personId)) return due.subtract(sharedPartOf(due));
        for (ClaimShare s : shares) if (s.getPersonId().equals(personId)) return s.partOf(due);
        return null;
    }
}
