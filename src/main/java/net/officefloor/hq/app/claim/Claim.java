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

    /** The sheet's number for this claim, given when it is settled or approved (none while DRAFT, OPEN, PENDING or REVIEW; one numbered earlier keeps it); a VOID claim keeps the number it had. */
    @Column(name = "claim_number")
    private String number;

    /** The per-period sequence the number was taken from (P&lt;period id&gt;, or X for no period); null for a sheet-wide number. */
    @Column(name = "number_seq")
    private String numberSeq;

    /** The number's place in its per-period sequence; null for a sheet-wide number. */
    @Column(name = "number_seq_n")
    private Long numberSeqN;

    /** The due fixed when the claim was settled; null while unsettled, or when its grade had no rate then. */
    @Column(name = "settled_due", precision = 15, scale = 2)
    private BigDecimal settledDue;

    /** Who opened the claim; null until it is opened. */
    @Column(name = "opened_by", length = 100)
    private String openedBy;

    @Column(name = "last_edited_by", length = 100)
    private String lastEditedBy;

    /** Whether the person's latest statement bound this claim to the figure it had then. */
    @Column(name = "stated", nullable = false)
    private boolean stated;

    /** Whether a steward has waived the claim's late charge: it bears none from then on. */
    @Column(name = "waived", nullable = false)
    private boolean waived;

    /** Whether the claim is held: while open (OPEN or PENDING) it counts in no live total, as a held
     *  person's claims do, unless a statement binds it. */
    @Column(name = "held", nullable = false)
    private boolean held;

    /** The figure the latest statement bound this claim to; null when unbound, or when it was n/a. */
    @Column(name = "stated_due", precision = 15, scale = 2)
    private BigDecimal statedDue;

    /** The number of the SETTLED claim (same person) this one corrects; null unless it is a correction. */
    @Column(name = "corrects")
    private String corrects;

    /** The claim's place in the list, newest (highest) first; taken anew when it moves to another person. */
    @Column(name = "list_order")
    private Long listOrder;

    /** The id the claim was first added under, kept when it is copied to another sheet; null: its own id. */
    @Column(name = "added_seq")
    private Long addedSeq;

    /** The date the claim is due by: fixed when it was created (its date plus the terms in force on the day it was created). */
    /** Who has this claim's editor open (it is locked for everyone else); null when no one does. */
    @Column(name = "locked_by", length = 100)
    private String lockedBy;

    @Column(name = "due_by", nullable = false)
    private LocalDate dueBy;

    /** The business-day terms the due-by was fixed with; a holiday added later re-fixes it with these. Null when
     *  there are none to re-fix it with: a claim stored before they were kept, or one whose due-by a steward set
     *  directly (it stays as set). */
    @Column(name = "due_terms")
    private Integer dueTerms;

    /** The date the claim is deferred until; null when it was never deferred. */
    @Column(name = "deferred_until")
    private LocalDate deferredUntil;

    /** The last sheet-today a reminder was written for the claim; null when never reminded. */
    @Column(name = "reminded_on")
    private LocalDate remindedOn;

    /** The sheet's today when the claim last went to REVIEW (its review day); null when it never has. */
    @Column(name = "review_day")
    private LocalDate reviewDay;

    /** The sheet's today when the claim last went to PENDING (its pending day); null when it never has. */
    @Column(name = "pending_day")
    private LocalDate pendingDay;

    /** The user a steward assigned the claim to review (trimmed); null when no one has been. */
    @Column(name = "review_assignee", length = 100)
    private String reviewAssignee;

    /** Whether a reminder has escalated the claim; a claim is escalated at most once. */
    @Column(name = "escalated", nullable = false)
    private boolean escalated;

    /** How many proofs the claim has; raised by one at a time. */
    @Column(name = "proofs", nullable = false)
    private int proofs;

    /** How many of the claim's proofs are receipts. */
    @Column(name = "proof_receipts", nullable = false)
    private int proofReceipts;

    /** How many of the claim's proofs are photos. */
    @Column(name = "proof_photos", nullable = false)
    private int proofPhotos;

    /** The number of the claim this one was split off; null unless it was split off another. */
    @Column(name = "split_from", length = 220)
    private String splitFrom;

    /** The number of the bulk settle batch that settled it (or sent it PENDING); null when none did. */
    @Column(name = "settle_batch")
    private Integer settleBatch;

    /** Whether the claim was added while its period was soft-closed. */
    @Column(name = "late_entry", nullable = false)
    private boolean lateEntry;

    /** The claim's external reference, trimmed; null when it has none. */
    @Column(name = "ref", length = 200)
    private String ref;

    /** The reference as compared on the sheet (lower case); null when it has none. */
    @Column(name = "ref_key", length = 200)
    private String refKey;

    /** The claim's tags: trimmed, lower-cased, without repeats, sorted and comma separated; null when it has none. */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** The reason the claim was voided with, from the sheet's list; null when none was given. */
    @Column(name = "void_reason", length = 200)
    private String voidReason;

    protected Claim() {
    }

    /** Tags as given (comma separated) in their stored form: each trimmed and lower-cased, blanks and
     *  repeats dropped, sorted and joined by commas; null when there are none. */
    public static String tagsOf(String tags) {
        if (tags == null) {
            return null;
        }
        String joined = java.util.Arrays.stream(tags.split(","))
                .map(t -> t.trim().toLowerCase(java.util.Locale.ROOT))
                .filter(t -> !t.isEmpty())
                .distinct()
                .sorted()
                .collect(java.util.stream.Collectors.joining(","));
        return joined.isEmpty() ? null : joined;
    }

    /** Set the claim's tags (comma separated; blank: none). */
    public void tag(String tags) {
        this.tags = tagsOf(tags);
    }

    public String getTags() {
        return tags;
    }

    /** Record the reason the claim was voided with (null: none). */
    public void voidedFor(String reason) {
        this.voidReason = reason;
    }

    public String getVoidReason() {
        return voidReason;
    }

    /** The reference as given: trimmed, and null when blank. */
    public static String refOf(String ref) {
        return ref == null || ref.isBlank() ? null : ref.trim();
    }

    /** The key a reference is compared by on its sheet (without regard to case); null for none. */
    public static String refKeyOf(String ref) {
        String r = refOf(ref);
        return r == null ? null : r.toLowerCase(java.util.Locale.ROOT);
    }

    /** Set the claim's external reference (blank: none). */
    public void reference(String ref) {
        this.ref = refOf(ref);
        this.refKey = refKeyOf(ref);
    }

    public String getRef() {
        return ref;
    }

    /** Mark the claim as added while its period was soft-closed. */
    public void markLateEntry() {
        this.lateEntry = true;
    }

    public boolean isLateEntry() {
        return lateEntry;
    }

    /**
     * Split {@code part} off this claim: it keeps the rest of its amount and loses any figure a
     * statement bound it to.
     */
    public void splitOff(BigDecimal part) {
        this.amount = this.amount.subtract(part).setScale(2, RoundingMode.UNNECESSARY);
        unbind();
    }

    /** Record the number of the claim this one was split off. */
    public void splitFrom(String number) {
        this.splitFrom = number;
    }

    /** Record the bulk settle batch that settled it; null when it was not settled by one. */
    public void settledInBatch(Integer batch) {
        this.settleBatch = batch;
    }

    public Integer getSettleBatch() {
        return settleBatch;
    }

    public String getSplitFrom() {
        return splitFrom;
    }

    /** Who has this claim's editor open; null when no one does. */
    public String getLockedBy() {
        return lockedBy;
    }

    /** Lock the claim for everyone but this user (null: release it). */
    public void lockFor(String user) {
        this.lockedBy = user;
    }

    /** Whether another user than this one holds the claim's editor open. */
    public boolean isLockedAgainst(String user) {
        return lockedBy != null && !lockedBy.equals(user);
    }

    /** The kinds a proof may be. */
    public static final String RECEIPT = "receipt", PHOTO = "photo";

    /** Raise the claim's proofs count by one, a proof of a kind (receipt or photo). */
    public void addProof(String kind) {
        this.proofs++;
        if (PHOTO.equals(kind)) {
            this.proofPhotos++;
        } else {
            this.proofReceipts++;
        }
    }

    /** How many of the claim's proofs are of a kind (receipt or photo). */
    public int proofsOf(String kind) {
        return PHOTO.equals(kind) ? proofPhotos : RECEIPT.equals(kind) ? proofReceipts : 0;
    }

    public int getProofReceipts() {
        return proofReceipts;
    }

    public int getProofPhotos() {
        return proofPhotos;
    }

    public int getProofs() {
        return proofs;
    }

    /** Defer the claim until a date. */
    public void deferUntil(LocalDate until) {
        this.deferredUntil = until;
    }

    public LocalDate getDeferredUntil() {
        return deferredUntil;
    }

    /** Mark the claim reminded on a day. */
    public void remindOn(LocalDate on) {
        this.remindedOn = on;
    }

    public LocalDate getRemindedOn() {
        return remindedOn;
    }

    /** Record the sheet's today the claim went to REVIEW. */
    public void sentToReviewOn(LocalDate day) {
        this.reviewDay = day;
    }

    /** The sheet's today when the claim last went to REVIEW; null when it never has. */
    public LocalDate getReviewDay() {
        return reviewDay;
    }

    /** Record the sheet's today the claim went to PENDING. */
    public void wentPendingOn(LocalDate day) {
        this.pendingDay = day;
    }

    /** The sheet's today when the claim last went to PENDING; null when it never has. */
    public LocalDate getPendingDay() {
        return pendingDay;
    }

    /** Assign the claim to a user to review. */
    public void assignReviewTo(String user) {
        this.reviewAssignee = user;
    }

    /** The user the claim is assigned to review; null when no one has been. */
    public String getReviewAssignee() {
        return reviewAssignee;
    }

    /** Mark the claim escalated. */
    public void escalate() {
        this.escalated = true;
    }

    public boolean isEscalated() {
        return escalated;
    }

    /**
     * Whether the claim's deferral is in effect as of the sheet's today: it has a deferred-until date
     * the sheet's today has not reached, it is in a counting status, and no statement binds it. A claim
     * deferred while a statement binds it stays in the totals and can be settled; the deferral takes
     * effect only once the binding ends (the statement is cancelled, or the next one leaves it unbound).
     * A deferred claim counts in no total, is not overdue and cannot be settled.
     */
    public boolean isDeferredOn(LocalDate today) {
        return !stated && status.counts() && deferredUntil != null && today != null && today.isBefore(deferredUntil);
    }

    public Claim(String sheetId, Long personId, BigDecimal amount, LocalDate date, LocalDate dueBy, int dueTerms,
            String note, String corrects) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.dueBy = dueBy;
        this.dueTerms = dueTerms;
        change(amount, date, note, corrects);
    }

    /**
     * Where the claim stands in the order claims were added to the store: the id it was first added
     * under (kept when it is copied to another sheet). A forward-only rate applies only to claims
     * added after it was saved (see {@code Rate#appliesTo}).
     */
    public Long getAddedSeq() {
        return addedSeq != null ? addedSeq : id;
    }

    /**
     * A copy of the claim for a person on another sheet: its amount, date, note, status, due-by,
     * frozen (settled) figure, deferral, proofs, tags, its place in the order claims were added and the rest are kept; it has no number yet
     * (the other sheet gives it one), no figure a statement bound, no reference, no settle batch and
     * no one holding its editor. {@code corrects} and {@code splitFrom} are the numbers it names, as
     * renumbered on the other sheet.
     */
    public Claim transferredTo(String sheetId, Long personId, long order) {
        Claim c = new Claim();
        c.sheetId = sheetId;
        c.personId = personId;
        c.amount = amount;
        c.date = date;
        c.note = note;
        c.status = status;
        c.settledDue = settledDue;
        c.openedBy = openedBy;
        c.lastEditedBy = lastEditedBy;
        c.corrects = corrects;
        c.listOrder = order;
        c.addedSeq = getAddedSeq();
        c.dueBy = dueBy;
        c.dueTerms = dueTerms;
        c.deferredUntil = deferredUntil;
        c.remindedOn = remindedOn;
        c.escalated = escalated;
        c.reviewDay = reviewDay;
        c.pendingDay = pendingDay;
        c.proofs = proofs;
        c.proofReceipts = proofReceipts;
        c.proofPhotos = proofPhotos;
        c.splitFrom = splitFrom;
        c.lateEntry = lateEntry;
        c.tags = tags;
        c.voidReason = voidReason;
        c.waived = waived;
        c.held = held;
        return c;
    }

    /** Name the claims this one corrects and was split off by their numbers on its (new) sheet. */
    public void renameLinks(String corrects, String splitFrom) {
        this.corrects = corrects;
        this.splitFrom = splitFrom;
    }

    /** Give the claim its place in the list (newest first). */
    public void listAt(long order) {
        this.listOrder = order;
    }

    /**
     * Move the claim to another person: it keeps its date (its number is given anew by the service), loses any figure a statement
     * bound it to, and is listed at {@code order} (as the new person's newest claim).
     */
    public void reassignTo(Long personId, long order) {
        this.personId = personId;
        unbind();
        this.listOrder = order;
    }

    /**
     * Move the claim to another person as a merge does: it keeps its date and any figure a statement
     * bound it to, and is listed at {@code order} (as the new person's newest claim).
     */
    public void mergeInto(Long personId, long order) {
        this.personId = personId;
        this.listOrder = order;
    }

    /** Bind the claim as another is bound (a copy keeping the figure a statement bound the original to). */
    public void bindAs(Claim other) {
        this.stated = other.stated;
        this.statedDue = other.statedDue;
    }

    public Long getListOrder() {
        return listOrder;
    }

    /** Waive the claim's late charge. */
    public void waive() {
        this.waived = true;
    }

    public boolean isWaived() {
        return waived;
    }

    /** Hold (true) or release (false) the claim. */
    public void hold(boolean held) {
        this.held = held;
    }

    public boolean isHeld() {
        return held;
    }

    /** Re-date the claim: only its date changes (its due-by, number and any bound figure stay). */
    public void redate(LocalDate date) {
        this.date = date;
    }

    public String getNumberSeq() {
        return numberSeq;
    }

    public Long getNumberSeqN() {
        return numberSeqN;
    }

    /** Set the claim's amount, date, note and the number it corrects (null: not a correction). */
    public void change(BigDecimal amount, LocalDate date, String note, String corrects) {
        this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        this.date = date;
        this.note = note == null ? "" : note;
        this.corrects = corrects;
    }

    /** The number of the claim this one corrects; null unless it is a correction. */
    public String getCorrects() {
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

    /** Give the claim its sheet-wide number. */
    public void number(long number) {
        this.number = Long.toString(number);
        this.numberSeq = null;
        this.numberSeqN = null;
    }

    /** Give the claim a number within a sequence: {@code label} shown, the {@code n}th of {@code seq}. */
    public void number(String label, String seq, long n) {
        this.number = label;
        this.numberSeq = seq;
        this.numberSeqN = n;
    }

    /** Record who opened the claim. */
    public void openedBy(String user) {
        this.openedBy = user;
    }

    public String getOpenedBy() {
        return openedBy;
    }

    /** Record who last edited the claim. */
    public void editedBy(String user) {
        this.lastEditedBy = user;
    }

    public String getLastEditedBy() {
        return lastEditedBy;
    }

    /** Whether the user opened the claim or last edited it: four eyes keep them from settling or approving it. */
    public boolean isOpenerOrEditor(String user) {
        return user.equals(openedBy) || user.equals(lastEditedBy);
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

    public String getNumber() {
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

    public LocalDate getDueBy() {
        return dueBy;
    }

    /** The business-day terms the due-by was fixed with (null for a claim stored before they were kept). */
    public Integer getDueTerms() {
        return dueTerms;
    }

    /** Re-fix the due-by (a holiday was added): worked out again over the sheet's holidays now. */
    public void refixDueBy(LocalDate dueBy) {
        this.dueBy = dueBy;
    }

    /** A steward sets the due-by directly: it stays as set, so a holiday added later does not re-fix it. */
    public void setDueBy(LocalDate dueBy) {
        this.dueBy = dueBy;
        this.dueTerms = null;
    }

    public LocalDate getDate() {
        return date;
    }

    public String getNote() {
        return note;
    }
}
