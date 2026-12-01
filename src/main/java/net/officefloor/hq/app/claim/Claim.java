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

/** A claim made by a person on a sheet: an amount (two decimals), a date, a note and a status. A
 *  negative amount is a correction: it names the number of the SETTLED claim of the same person it corrects. */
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

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "claim_date", nullable = false)
    private LocalDate date;

    @Column(nullable = false)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ClaimStatus status = ClaimStatus.DRAFT;

    /** The sheet's number given when settled (or approved); none before then; a voided settled claim
     *  keeps the number it had (never reused). Claims numbered when opened, before numbering moved to
     *  settlement, keep their numbers. */
    @Column(name = "claim_number")
    private String number;

    /** The due fixed when settled; null while not settled or when the grade had no rate then. */
    @Column(name = "settled_due", precision = 19, scale = 2)
    private BigDecimal settledDue;

    /** Who opened the claim; null while a draft. */
    @Column(name = "opened_by", length = 200)
    private String openedBy;

    /** The sheet's today when the claim last went to REVIEW; null when it never has. */
    @Column(name = "review_day")
    private LocalDate reviewDay;

    /** The sheet's today when the claim last went to PENDING; null when it never has. */
    @Column(name = "pending_day")
    private LocalDate pendingDay;

    /** Who last edited the claim; null when never edited. */
    @Column(name = "edited_by", length = 200)
    private String editedBy;

    /** The bulk-settle batch that settled it (or made it PENDING); null when none. */
    @Column(name = "settle_batch")
    private Integer settleBatch;

    /** Whether the person's last statement bound this claim to the figure it had then. */
    @Column(nullable = false)
    private boolean stated;

    /** The due (late charge and floor included) bound by the last statement; null when not stated or when that figure was n/a. */
    @Column(name = "stated_due", precision = 19, scale = 2)
    private BigDecimal statedDue;

    /** The number of the SETTLED claim of the same person this correction corrects; null when not a correction. */
    @Column(name = "corrects")
    private String corrects;

    /** The claim's place in the list (newest first): set when added, and again when reassigned. */
    @Column(name = "list_order", nullable = false)
    private Long listOrder;

    /** The order the claim was added in, across the store: null for its own id; a clone of a claim
     *  keeps the mark of the claim it copies. */
    @Column(name = "added_mark")
    private Long addedMark;

    /** The date the claim is due by: fixed when it is created (its date plus the terms in force on the
     *  day it was created, the sheet's today then: the person's own, else their grade's, else the
     *  sheet's); it does not follow later changes to the terms or the claim's date. */
    @Column(name = "due_by", nullable = false)
    private LocalDate dueBy;

    /** The terms (business days) the due-by was fixed with; kept so the due-by can be worked out again
     *  from the claim's date when the sheet's holidays change. */
    @Column(name = "terms")
    private Integer terms;

    /** Whether a steward has set the due-by directly: it then stays as set, whatever the sheet's
     *  holidays do later. */
    @Column(name = "due_by_set", nullable = false)
    private boolean dueBySet;

    /** The date the claim is deferred until; null when never deferred. While the sheet's today is
     *  before it an OPEN claim counts in no total, is not overdue, cannot be settled and is left
     *  unbound by a statement; from that day on it is an OPEN claim like any other. */
    @Column(name = "deferred_until")
    private LocalDate deferredUntil;

    /** The last day (the sheet's today then) a reminder was written for the claim; null when never reminded. */
    @Column(name = "reminded")
    private LocalDate reminded;

    /** Whether the claim has been escalated by a reminder (once per claim ever). */
    @Column(nullable = false)
    private boolean escalated;

    /** Whether a steward has waived the claim's late charge: it bears none from then on. */
    @Column(nullable = false)
    private boolean waived;

    /** Whether the claim is held: it still counts in every total. */
    @Column(nullable = false)
    private boolean held;

    /** The user a steward assigned the claim's review to; null when never assigned. */
    @Column(name = "review_assigned", length = 200)
    private String reviewAssigned;

    /** How many proofs the claim has: raised by one at a time. */
    @Column(nullable = false)
    private int proofs;

    /** How many of the proofs are receipts. */
    @Column(name = "proofs_receipt", nullable = false)
    private int proofsReceipt;

    /** How many of the proofs are photos. */
    @Column(name = "proofs_photo", nullable = false)
    private int proofsPhoto;

    /** The number of the claim this one was split off; null when it was not split off another. */
    @Column(name = "split_from", length = 220)
    private String splitFrom;

    /** Who holds the claim's editor open (null when no one): the claim is locked for everyone else. */
    @Column(name = "locked_by", length = 200)
    private String lockedBy;

    /** Whether the claim was added while its period was soft-closed. */
    @Column(name = "late_entry", nullable = false)
    private boolean lateEntry;

    /** The claim's external reference (spaces around it removed); null when none. */
    @Column(name = "ref", length = 200)
    private String ref;

    /** The reference as compared on the sheet (lower-cased); null when none. */
    @Column(name = "ref_key", length = 200)
    private String refKey;

    /** The claim's tags, sorted and comma separated (no spaces); null when none. */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** The reason it was voided with, from the sheet's list; null when voided without one, or not void. */
    @Column(name = "void_reason", length = 200)
    private String voidReason;

    protected Claim() {
    }

    public Claim(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String corrects,
            Long listOrder, LocalDate dueBy) {
        this.sheetId = sheetId;
        this.dueBy = dueBy;
        this.listOrder = listOrder;
        this.personId = personId;
        update(amount, date, note, corrects);
    }

    public void update(BigDecimal amount, LocalDate date, String note, String corrects) {
        this.amount = amount;
        this.date = date;
        this.note = note;
        this.corrects = corrects;
    }

    /** Move the claim to a new date: its due-by, number and any bound figure stay as they are. */
    public void redate(LocalDate date) {
        this.date = date;
    }

    /** Whether this claim is a correction: its amount is negative. Its due has no floor and no late charge. */
    public boolean isCorrection() {
        return amount.signum() < 0;
    }

    public String getCorrects() {
        return corrects;
    }

    /** The order the claim was added in, across the store (see {@code addedMark}): compared with a
     *  forward-only rate's mark to tell whether the claim was added after the rate was saved. */
    public Long getAddedMark() {
        return addedMark != null ? addedMark : id;
    }

    /** Keep the mark of the claim this one copies (a clone of a sheet). */
    public void setAddedMark(Long addedMark) {
        this.addedMark = addedMark;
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

    public LocalDate getDueBy() {
        return dueBy;
    }

    /** The terms (business days) the due-by was fixed with; null when not known. */
    public Integer getTerms() {
        return terms;
    }

    public void setTerms(Integer terms) {
        this.terms = terms;
    }

    /** Re-fix the due-by (with the terms it was fixed with) over the sheet's holidays as they are now. */
    public void refixDueBy(LocalDate dueBy) {
        this.dueBy = dueBy;
    }

    /** A steward's direct setting of the due-by: it stays as set (never re-fixed for holidays). */
    public void setDueBy(LocalDate dueBy) {
        this.dueBy = dueBy;
        this.dueBySet = true;
    }

    /** Whether the due-by was set directly by a steward (and so is never re-fixed). */
    public boolean isDueBySet() {
        return dueBySet;
    }

    /** The date that places the claim in a period: its due-by as fixed at creation (its date for a
     *  claim made before due-bys were kept). */
    public LocalDate getPeriodDate() {
        return dueBy != null ? dueBy : date;
    }

    public String getNote() {
        return note;
    }

    public ClaimStatus getStatus() {
        return status;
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

    public LocalDate getReviewDay() {
        return reviewDay;
    }

    public void setReviewDay(LocalDate reviewDay) {
        this.reviewDay = reviewDay;
    }

    public LocalDate getPendingDay() {
        return pendingDay;
    }

    public void setPendingDay(LocalDate pendingDay) {
        this.pendingDay = pendingDay;
    }

    public Integer getSettleBatch() {
        return settleBatch;
    }

    public void setSettleBatch(Integer settleBatch) {
        this.settleBatch = settleBatch;
    }

    public String getEditedBy() {
        return editedBy;
    }

    public void setEditedBy(String editedBy) {
        this.editedBy = editedBy;
    }

    /** Whether the user opened or last edited the claim: they may not settle or approve it. */
    public boolean isOpenedOrEditedBy(String user) {
        return user.equals(openedBy) || user.equals(editedBy);
    }

    public boolean isStated() {
        return stated;
    }

    public BigDecimal getStatedDue() {
        return statedDue;
    }

    /** Whether the claim shows and totals the figure its last statement bound: a stated claim does,
     *  PENDING included, like any other claim that counts. */
    public boolean isBound() {
        return stated;
    }

    /** Bind the claim to a figure (null: n/a) taken by a statement. */
    public void bind(BigDecimal due) {
        this.stated = true;
        this.statedDue = due;
    }

    /** Move the claim, whatever its status, to the person another was merged into, at a place in the
     *  list: it keeps its number, date and status, and any figure a statement bound it to. */
    public void mergeInto(Long personId, Long listOrder) {
        this.personId = personId;
        this.listOrder = listOrder;
    }

    /** The claim's place in its person's list (newer listed first); null for a claim from before places were kept. */
    public Long getListOrder() {
        return listOrder;
    }

    /** Move the claim back to the person a merge took it from, at the place it had in their list. */
    public void unmergeTo(Long personId, Long listOrder) {
        this.personId = personId;
        this.listOrder = listOrder;
    }

    /** Release the claim from a statement: its figure is live again. */
    public void unbind() {
        this.stated = false;
        this.statedDue = null;
    }

    /** Move to the given status; refused when the current status does not allow it. */
    public void changeStatus(ClaimStatus next) {
        if (!status.canBecome(next)) {
            throw new ClaimStatusConflictException(id, status, next);
        }
        this.status = next;
        // only a draft has an editor: a claim that leaves DRAFT drops any lock on it
        if (next != ClaimStatus.DRAFT) {
            this.lockedBy = null;
        }
    }

    /** Move the claim to another person, listed as their newest: it keeps its number and date and is
     *  released from any statement that bound it (live again until its new person's next statement). */
    public void reassign(Long personId, Long listOrder) {
        if (status != ClaimStatus.DRAFT && status != ClaimStatus.OPEN && status != ClaimStatus.PENDING) {
            throw new ClaimNotMovableException("A " + status + " claim cannot move to another person");
        }
        this.personId = personId;
        this.listOrder = listOrder;
        unbind();
    }

    public LocalDate getDeferredUntil() {
        return deferredUntil;
    }

    /** Defer the claim until the given date. */
    public void deferUntil(LocalDate until) {
        this.deferredUntil = until;
    }

    /** Whether the claim is deferred on `today`: it is not bound by a statement (a deferral takes
     *  effect only once the binding ends), its deferred-until date is after today, and it is OPEN — or
     *  SETTLED, as a deferred claim can be settled only while a statement binds it, and its deferral
     *  then takes effect once the binding ends (counting in no total). */
    public boolean isDeferredOn(LocalDate today) {
        return (status == ClaimStatus.OPEN || status == ClaimStatus.SETTLED) && !stated && deferredUntil != null && today != null
                && today.isBefore(deferredUntil);
    }

    public LocalDate getReminded() {
        return reminded;
    }

    /** Whether the claim may be reminded on `today`: it is OPEN or PENDING and not yet reminded that day. */
    public boolean isRemindableOn(LocalDate today) {
        return (status == ClaimStatus.OPEN || status == ClaimStatus.PENDING) && !today.equals(reminded);
    }

    public boolean isEscalated() {
        return escalated;
    }

    /** Whether reminding on `today` escalates the claim: it was not escalated before and its previous
     *  reminder was at least `gap` days before `today` (a null gap: off). */
    public boolean escalatesOn(LocalDate today, Integer gap) {
        return gap != null && !escalated && reminded != null && !reminded.plusDays(gap).isAfter(today);
    }

    /** Whether the claim's late charge has been waived. */
    public boolean isWaived() {
        return waived;
    }

    /** Whether the claim is held. */
    public boolean isHeld() {
        return held;
    }

    /** Hold the claim, or release it when held. */
    public void toggleHeld() {
        this.held = !held;
    }

    /** The user the claim's review is assigned to; null when never assigned. */
    public String getReviewAssigned() {
        return reviewAssigned;
    }

    /** Assign the claim's review to a user. */
    public void assignReview(String user) {
        this.reviewAssigned = user;
    }

    /** Waive the claim's late charge: it bears none from now on. */
    public void waive() {
        this.waived = true;
    }

    /** Record that the claim was escalated. */
    public void escalate() {
        this.escalated = true;
    }

    /** Record a reminder written on `today`. */
    public void remind(LocalDate today) {
        this.reminded = today;
    }

    public int getProofs() {
        return proofs;
    }

    /** How many proofs of the kind (receipt or photo) the claim has. */
    public int getProofs(ProofKind kind) {
        return kind == ProofKind.PHOTO ? proofsPhoto : proofsReceipt;
    }

    /** Raise the proofs count by one, a proof of the kind given. */
    public void addProof(ProofKind kind) {
        this.proofs++;
        if (kind == ProofKind.PHOTO) {
            this.proofsPhoto++;
        } else {
            this.proofsReceipt++;
        }
    }

    public String getSplitFrom() {
        return splitFrom;
    }

    public void setSplitFrom(String splitFrom) {
        this.splitFrom = splitFrom;
    }

    /** Take `part` off the claim's amount (a split): it keeps the rest and is released from any statement. */
    public void splitOff(java.math.BigDecimal part) {
        this.amount = amount.subtract(part);
        unbind();
    }

    public String getLockedBy() {
        return lockedBy;
    }

    /** Whether another user than `user` holds the claim's editor open. */
    public boolean isLockedFor(String user) {
        return lockedBy != null && !lockedBy.equals(user);
    }

    public void lock(String user) {
        this.lockedBy = user;
    }

    public void unlock() {
        this.lockedBy = null;
    }

    /** A reference as given: spaces around it removed; null when blank (no reference). */
    public static String refOf(String ref) {
        return ref == null || ref.isBlank() ? null : ref.strip();
    }

    /** The key a reference is compared by on its sheet (without regard to case); null for none. */
    public static String refKeyOf(String ref) {
        String r = refOf(ref);
        return r == null ? null : r.toLowerCase(java.util.Locale.ROOT);
    }

    public String getRef() {
        return ref;
    }

    /** Set the claim's external reference (blank: none). */
    public void setRef(String ref) {
        this.ref = refOf(ref);
        this.refKey = refKeyOf(ref);
    }

    public boolean isLateEntry() {
        return lateEntry;
    }

    public void markLateEntry() {
        this.lateEntry = true;
    }

    /** Tags as given (comma separated): each trimmed and lower-cased, blanks and repeats dropped, sorted. */
    public static java.util.List<String> tagsOf(String tags) {
        if (tags == null) {
            return java.util.List.of();
        }
        return java.util.Arrays.stream(tags.split(",")).map(t -> t.strip().toLowerCase(java.util.Locale.ROOT))
                .filter(t -> !t.isEmpty()).distinct().sorted().toList();
    }

    /** The reason it was voided with; null when none. */
    public String getVoidReason() {
        return voidReason;
    }

    public void setVoidReason(String voidReason) {
        this.voidReason = voidReason;
    }

    /** The claim's tags, sorted; empty when none. */
    public java.util.List<String> getTags() {
        return tagsOf(tags);
    }

    /** Set the claim's tags (comma separated; blank: none). */
    public void setTags(String tags) {
        java.util.List<String> list = tagsOf(tags);
        this.tags = list.isEmpty() ? null : String.join(",", list);
    }

    /**
     * A copy of the claim for its person transferred to another sheet: its status, dates, note, tags,
     * proofs, frozen (settled) figure and any figure a statement bound it to kept, under the number given
     * there (null when it had none). Its reference is not carried, and it belongs to no
     * settle batch and has no editor open.
     */
    public Claim transferTo(String toSheetId, Long toPersonId, Long toListOrder, String toNumber,
            java.util.function.UnaryOperator<String> renumber) {
        Claim c = new Claim(toSheetId, toPersonId, amount, date, note, renumber.apply(corrects), toListOrder, dueBy);
        c.status = status;
        c.number = toNumber;
        c.settledDue = settledDue;
        c.openedBy = openedBy;
        c.reviewDay = reviewDay;
        c.pendingDay = pendingDay;
        c.editedBy = editedBy;
        c.terms = terms;
        c.deferredUntil = deferredUntil;
        c.reminded = reminded;
        c.escalated = escalated;
        c.waived = waived;
        c.dueBySet = dueBySet;
        c.held = held;
        c.reviewAssigned = reviewAssigned;
        c.proofs = proofs;
        c.proofsReceipt = proofsReceipt;
        c.proofsPhoto = proofsPhoto;
        c.splitFrom = renumber.apply(splitFrom);
        c.lateEntry = lateEntry;
        c.tags = tags;
        c.voidReason = voidReason;
        c.stated = stated;
        c.statedDue = statedDue;
        return c;
    }
}
