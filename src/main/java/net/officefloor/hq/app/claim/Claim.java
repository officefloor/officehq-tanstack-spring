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
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** A claim made by a person on a sheet. */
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
    @Column(name = "status", nullable = false, length = 10)
    private ClaimStatus status = ClaimStatus.DRAFT;

    /** The claim's number on its sheet, given when it is settled or approved and kept (never reused) when it is voided; none for a claim not yet settled (claims numbered on opening before this keep theirs). */
    @Column(name = "claim_number")
    private Integer sheetNumber;

    /** The number the claim shows: its sheet-wide number, or its number in its period's series (P1-1, X-1). */
    @Column(name = "number_label", length = 120)
    private String number;

    /** The series a period-numbered claim is numbered in (the period's id, or X); null for a sheet-wide number. */
    @Column(name = "number_series", length = 40)
    private String numberSeries;

    /** The claim's place in its series; null for a sheet-wide number. */
    @Column(name = "number_seq")
    private Integer numberSeq;

    /** The due fixed when the claim was settled; null while it is live (or settled with no rate). */
    @Column(name = "settled_due", precision = 14, scale = 2)
    private BigDecimal settledDue;

    /** Who opened the claim; null for a claim never opened. */
    @Column(name = "opened_by", length = 100)
    private String openedBy;

    /** Who last edited the claim; null for a claim never edited. */
    @Column(name = "edited_by", length = 100)
    private String editedBy;

    /** Whether the claim is bound by its person's last statement. */
    @Column(name = "stated", nullable = false)
    private boolean stated;

    /** The figure the claim was bound to by the last statement; null when unbound (or bound with no rate). */
    @Column(name = "stated_due", precision = 14, scale = 2)
    private BigDecimal statedDue;

    /** The number of the settled claim this one corrects; set only on a correction (a negative amount). */
    @Column(name = "corrects", length = 120)
    private String corrects;

    /** The claim's place in its person's list, newest (highest) first: set by the store as the claim
     *  is added and again as it moves to another person. */
    @Column(name = "listed", insertable = false, updatable = false)
    private Long listed;

    /** When the claim was added to its sheet, in the order shared with forward-only rates (see
     *  {@code RateService}); null only before it is first saved. A clone keeps it. */
    @Column(name = "added_seq")
    private Long addedSeq;

    /** The claim's due-by: fixed when it is created as the terms-th business day after its date (skipping weekends and the sheet's holidays), with the person's own terms, else their grade's, else the sheet's, in force on its date. */
    @Column(name = "due_by", nullable = false)
    private LocalDate dueBy;

    /** The terms (business days) the due-by was fixed with; null only for a claim from before they were kept. */
    @Column(name = "terms")
    private Integer terms;

    /** Whether a steward set the due-by directly: it then stays as set, whatever holidays are added later. */
    @Column(name = "due_by_set", nullable = false)
    private boolean dueBySet;

    /** The date the claim is deferred until; null when it was never deferred. */
    @Column(name = "deferred_until")
    private LocalDate deferredUntil;

    /** The sheet's today when a steward waived the claim's late charge; null when it is not waived. */
    @Column(name = "waived_on")
    private LocalDate waivedOn;

    /** Whether the claim is held: it still counts in every total. */
    @Column(name = "held", nullable = false)
    private boolean held;

    /** The number of proofs added to the claim. */
    @Column(name = "proofs", nullable = false)
    private int proofs;

    /** The number of receipt proofs added to the claim. */
    @Column(name = "proofs_receipt", nullable = false)
    private int proofsReceipt;

    /** The number of photo proofs added to the claim. */
    @Column(name = "proofs_photo", nullable = false)
    private int proofsPhoto;

    /** The number of the claim this one was split off from; null for a claim not made by a split. */
    @Column(name = "split_from", length = 120)
    private String splitFrom;

    /** Whether the claim was added while its period was soft-closed. */
    @Column(name = "late_entry", nullable = false)
    private boolean lateEntry;

    /** Who holds the claim's editor open; null when no one does. */
    @Column(name = "locked_by", length = 100)
    private String lockedBy;

    /** The sheet's today when the editor was opened; the lock lapses once today moves on. */
    @Column(name = "locked_on")
    private LocalDate lockedOn;

    /** The sheet's today when a reminder was last written for the claim; null when never reminded. */
    @Column(name = "reminded_on")
    private LocalDate remindedOn;

    /** The sheet's today when the claim went to REVIEW; null when it never did. */
    @Column(name = "review_on")
    private LocalDate reviewOn;

    /** The sheet's today when the claim last went to PENDING; null when it never did. */
    @Column(name = "pending_on")
    private LocalDate pendingOn;

    /** The user a steward assigned the claim's review to (spaces around it removed); null when none. */
    @Column(name = "review_assignee", length = 100)
    private String reviewAssignee;

    /** Whether the claim was ever escalated by a reminder; once per claim ever. */
    @Column(name = "escalated", nullable = false)
    private boolean escalated;

    /** The claim's external reference, spaces around it removed; null for none. */
    @Column(name = "ext_ref", length = 120)
    private String ref;

    /** The reference's key (lower case), unique on the sheet; null for none. */
    @Column(name = "ref_key", length = 120)
    private String refKey;

    /** The claim's tags: trimmed, lower case, without repeats, sorted and comma separated; null for none. */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** The reason the claim was voided with; null when voided without one, or not void. */
    @Column(name = "void_reason", length = 100)
    private String voidReason;

    /** The number of the settle batch (bulk settle) that settled the claim; null for a claim not settled by one. */
    @Column(name = "settle_batch")
    private Integer settleBatch;

    protected Claim() {
    }

    public Claim(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note,
            String corrects, LocalDate dueBy, int terms) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.dueBy = dueBy;
        this.terms = terms;
        update(amount, date, note, corrects);
    }

    /** When the claim was added to its sheet, against the forward-only rates; null when not yet known. */
    public Long getAddedSeq() {
        return addedSeq;
    }

    /** Marks the claim as added now, unless it already carries when it was added (a clone). */
    void markAdded(long seq) {
        if (addedSeq == null) {
            addedSeq = seq;
        }
    }

    /**
     * A copy of the claim for a person on another sheet (a transfer): its amount, date, note,
     * due-by and terms, status and frozen settled figure, who opened, edited and voided it, its
     * deferral, proofs, reminder and tags. It is left without a number (given one by the caller),
     * free of any statement, and without its reference, its correction and split links, its settle
     * batch or any editor lock — those belong to the sheet it leaves.
     */
    Claim copyTo(String sheet, Long person) {
        Claim c = new Claim(sheet, person, amount, date, note, null, dueBy, terms == null ? 0 : terms);
        c.terms = terms;
        c.status = status;
        c.settledDue = settledDue;
        c.openedBy = openedBy;
        c.editedBy = editedBy;
        c.voidReason = voidReason;
        c.deferredUntil = deferredUntil;
        c.waivedOn = waivedOn;
        c.held = held;
        c.dueBySet = dueBySet;
        c.proofs = proofs;
        c.proofsReceipt = proofsReceipt;
        c.proofsPhoto = proofsPhoto;
        c.lateEntry = lateEntry;
        c.remindedOn = remindedOn;
        c.reviewOn = reviewOn;
        c.pendingOn = pendingOn;
        c.reviewAssignee = reviewAssignee;
        c.tags = tags;
        return c;
    }

    /**
     * A copy of the claim for the same person on a clone of its sheet: everything a transfer carries
     * (see {@link #copyTo}), and its reference, the numbers it corrects and was split from (put in
     * the clone's numbering by the caller). It is left without a number (given one by the caller),
     * free of any statement, without its settle batch or any editor lock.
     */
    Claim cloneTo(String sheet, Long person) {
        Claim c = copyTo(sheet, person);
        c.corrects = corrects;
        c.splitFrom = splitFrom;
        c.ref = ref;
        c.refKey = refKey;
        c.addedSeq = addedSeq;
        return c;
    }

    /** Puts the numbers the claim corrects and was split from in its sheet's numbering, by the map
     *  of old numbers to new; a number not in it is kept as it is. */
    void renumberLinks(java.util.Map<String, String> numbers) {
        if (corrects != null) {
            corrects = numbers.getOrDefault(corrects, corrects);
        }
        if (splitFrom != null) {
            splitFrom = numbers.getOrDefault(splitFrom, splitFrom);
        }
    }

    /** Changes the amount, date, note and the number it corrects. */
    public void update(BigDecimal amount, LocalDate date, String note, String corrects) {
        this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        this.date = date;
        this.note = note == null ? "" : note;
        this.corrects = corrects;
    }

    /** Whether the claim is a correction: a negative amount, with no floor and no late charge. */
    public boolean isCorrection() {
        return amount.signum() < 0;
    }

    /** Lowers the claim's amount as part of it is split off. */
    void reduceBy(BigDecimal part) {
        this.amount = this.amount.subtract(part).setScale(2, RoundingMode.UNNECESSARY);
    }

    /** Who holds the claim's editor open on the sheet's today; null when no one does. */
    public String lockHolder(LocalDate today) {
        return lockedBy != null && today.equals(lockedOn) ? lockedBy : null;
    }

    /** Whether another user than {@code user} holds the claim's editor open on the sheet's today. */
    public boolean isLockedAgainst(String user, LocalDate today) {
        String holder = lockHolder(today);
        return holder != null && !holder.equals(user);
    }

    /** Locks the claim's editor for the user on the sheet's today. */
    void lock(String user, LocalDate today) {
        this.lockedBy = user;
        this.lockedOn = today;
    }

    /** Releases the claim's editor lock. */
    void unlock() {
        this.lockedBy = null;
        this.lockedOn = null;
    }

    /** Records the number of the claim this one was split off from. */
    void splitFrom(String number) {
        this.splitFrom = number;
    }

    public String getSplitFrom() {
        return splitFrom;
    }

    /** Marks the claim as added while its period was soft-closed. */
    void markLateEntry() {
        this.lateEntry = true;
    }

    public boolean isLateEntry() {
        return lateEntry;
    }

    /** Holds or releases the claim. */
    void hold(boolean held) {
        this.held = held;
    }

    /** Whether the claim is held. */
    public boolean isHeld() {
        return held;
    }

    /** Waives the claim's late charge on the date. */
    void waive(LocalDate on) {
        this.waivedOn = on;
    }

    /** The date the claim's late charge was waived; null when it is not waived. */
    public LocalDate getWaivedOn() {
        return waivedOn;
    }

    /** Whether the claim's late charge is waived: it then bears no late charge, whatever its overdue state. */
    public boolean isWaived() {
        return waivedOn != null;
    }

    /** Whether the claim's late charge was waived on or before the day. */
    public boolean isWaivedAsOf(LocalDate day) {
        return waivedOn != null && !waivedOn.isAfter(day);
    }

    void deferUntil(LocalDate until) {
        this.deferredUntil = until;
    }

    /** Records that a reminder was written for the claim on the day. */
    void remind(LocalDate today) {
        this.remindedOn = today;
    }

    /** Records the sheet's today as the day the claim went to REVIEW. */
    void sentToReview(LocalDate today) {
        this.reviewOn = today;
    }

    /** Assigns the claim's review to the user. */
    void assignReview(String user) {
        this.reviewAssignee = user;
    }

    /** The user the claim's review is assigned to; null when none. */
    public String getReviewAssignee() {
        return reviewAssignee;
    }

    public LocalDate getReviewOn() {
        return reviewOn;
    }

    /** Whether the claim is in REVIEW past the SLA (days; null: none): its review day plus the SLA is before today. */
    public boolean isReviewLate(Integer sla, LocalDate today) {
        return status == ClaimStatus.REVIEW && sla != null && reviewOn != null
                && reviewOn.plusDays(sla).isBefore(today);
    }

    /** Records the sheet's today as the day the claim (last) went to PENDING. */
    void wentPending(LocalDate today) {
        this.pendingOn = today;
    }

    public LocalDate getPendingOn() {
        return pendingOn;
    }

    /** Whether the claim is PENDING past the SLA (days; null: none): its pending day plus the SLA is before today. */
    public boolean isPendingLate(Integer sla, LocalDate today) {
        return status == ClaimStatus.PENDING && sla != null && pendingOn != null
                && pendingOn.plusDays(sla).isBefore(today);
    }

    /** Marks the claim escalated. */
    void escalate() {
        this.escalated = true;
    }

    public boolean isEscalated() {
        return escalated;
    }

    public LocalDate getRemindedOn() {
        return remindedOn;
    }

    /** Raises the claim's proofs count, and its count of the kind, by one. */
    void addProof(ProofKind kind) {
        this.proofs++;
        if (kind == ProofKind.PHOTO) {
            this.proofsPhoto++;
        } else {
            this.proofsReceipt++;
        }
    }

    /** The number of proofs of the kind added to the claim. */
    public int getProofs(ProofKind kind) {
        return kind == ProofKind.PHOTO ? proofsPhoto : proofsReceipt;
    }

    public int getProofs() {
        return proofs;
    }

    public LocalDate getDeferredUntil() {
        return deferredUntil;
    }

    /** Whether the claim is deferred on the day: a deferred-until date the day has not reached, and not
     *  bound by a statement. A deferred claim counts in no total, is not overdue, cannot be settled and no
     *  statement binds it. A claim deferred while a statement binds it stays in the totals, counts and can be
     *  settled while bound: the deferral takes effect only once the binding ends (the statement is cancelled,
     *  or the next statement leaves it unbound), whatever its status by then. */
    public boolean isDeferredOn(LocalDate today) {
        return !stated && deferredUntil != null && today.isBefore(deferredUntil)
                && status.counts();
    }

    public LocalDate getDueBy() {
        return dueBy;
    }

    /** The terms (business days) the due-by was fixed with; null only for a claim from before they were kept. */
    public Integer getTerms() {
        return terms;
    }

    /** Whether a steward set the due-by directly (it stays as set). */
    public boolean isDueBySet() {
        return dueBySet;
    }

    /** Sets the due-by directly: it stays as set from now on. */
    void setDueByDirectly(LocalDate dueBy) {
        this.dueBy = dueBy;
        this.dueBySet = true;
    }

    /** Fixes the due-by again, as worked out from the claim's date with its terms. */
    public void refixDueBy(LocalDate dueBy, int terms) {
        this.dueBy = dueBy;
        this.terms = terms;
    }

    public String getCorrects() {
        return corrects;
    }

    /** Moves the claim to the next status; refused when its status does not allow it. */
    public void changeStatus(ClaimStatus next) {
        if (!status.canBecome(next)) {
            throw new ClaimStatusException(id, status, next);
        }
        this.status = next;
    }

    /** Keeps the reason the claim is voided with (null for none). */
    void voidReason(String reason) {
        this.voidReason = reason;
    }

    public String getVoidReason() {
        return voidReason;
    }

    /** Gives the claim its number when it is opened. */
    void number(int number) {
        this.sheetNumber = number;
        this.number = Integer.toString(number);
    }

    /** Gives the claim its number in a series as it is opened: <prefix>-<seq>. */
    void number(String series, String prefix, int seq) {
        this.numberSeries = series;
        this.numberSeq = seq;
        this.number = prefix + "-" + seq;
    }

    /** Moves the claim to a new date; its due-by stays as it was fixed. */
    void redate(LocalDate date) {
        this.date = date;
    }

    /** Frees the claim's place in its series, as it is about to be numbered in another. */
    void clearSeries() {
        this.numberSeries = null;
        this.numberSeq = null;
    }

    public String getNumberSeries() {
        return numberSeries;
    }

    public Integer getNumberSeq() {
        return numberSeq;
    }

    /** Fixes the claim's due as it is settled. */
    void settledDue(BigDecimal due) {
        this.settledDue = due;
    }

    /** Records who last edited the claim. */
    void editedBy(String user) {
        this.editedBy = user;
    }

    /** Whether the user opened or last edited the claim, and so may not settle or approve it. */
    public boolean handledBy(String user) {
        String who = user.strip();
        return who.equals(openedBy) || who.equals(editedBy);
    }

    /** Records who opened the claim. */
    void openedBy(String user) {
        this.openedBy = user;
    }

    /** The claim's place in its person's list, newest (highest) first. */
    public Long getListed() {
        return listed;
    }

    /** Moves the claim to another person on its sheet. */
    void reassign(Long personId) {
        this.personId = personId;
    }

    /** Binds the claim to the figure it has as a statement is taken. */
    public void bindToStatement(BigDecimal due) {
        this.stated = true;
        this.statedDue = due;
    }

    /** Frees the claim from any statement, so its due is live again. */
    public void unbindFromStatement() {
        this.stated = false;
        this.statedDue = null;
    }

    /** Whether the claim's figure is held by its statement now: any stated claim, a PENDING one
     *  included, shows and totals the figure its statement bound it to. */
    public boolean isBound() {
        return stated;
    }

    public boolean isStated() {
        return stated;
    }

    public BigDecimal getStatedDue() {
        return statedDue;
    }

    public String getEditedBy() {
        return editedBy;
    }

    public String getOpenedBy() {
        return openedBy;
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

    /** Sets the claim's external reference; a blank one is none. */
    void ref(String ref) {
        this.ref = normalRef(ref);
        this.refKey = refKeyOf(this.ref);
    }

    public String getRef() {
        return ref;
    }

    /** A reference as kept: spaces around it removed; null when blank. */
    public static String normalRef(String ref) {
        if (ref == null || ref.isBlank()) {
            return null;
        }
        return ref.strip();
    }

    /** The key a reference is compared by (without regard to case); null for none. */
    public static String refKeyOf(String ref) {
        String r = normalRef(ref);
        return r == null ? null : r.toLowerCase(java.util.Locale.ROOT);
    }

    /** Sets the claim's tags from a comma separated text (blank: none). */
    void tags(String text) {
        List<String> t = normalTags(text);
        this.tags = t.isEmpty() ? null : String.join(",", t);
    }

    /** The claim's tags, sorted; empty for none. */
    public List<String> getTags() {
        return tags == null ? List.of() : List.of(tags.split(","));
    }

    /** Tags as kept: each trimmed and lower-cased, blanks and repeats dropped, sorted. */
    public static List<String> normalTags(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        TreeSet<String> out = new TreeSet<>();
        for (String t : text.split(",")) {
            String tag = t.strip().toLowerCase(java.util.Locale.ROOT);
            if (!tag.isEmpty()) {
                out.add(tag);
            }
        }
        return new ArrayList<>(out);
    }

    /** Records the settle batch that settled the claim. */
    void settleBatch(int batch) {
        this.settleBatch = batch;
    }

    public Integer getSettleBatch() {
        return settleBatch;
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
