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
import net.officefloor.hq.app.people.Person;

/** A claim a person makes on a sheet: an amount (two decimals; negative only for a correction), a date and a note. */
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

    /** The claim's due-by: fixed when it is created, the terms-th business day after its date (the
     * person's own terms, else the terms of their grade, else the sheet's, each as in force on the
     * day it is created), skipping weekends and the sheet's holidays then. */
    @Column(name = "due_by", nullable = false)
    private LocalDate dueBy;

    /** The terms (business days) its due-by was fixed with; a holiday added later works the due-by
     * out again from its date with these terms. */
    @Column(name = "terms")
    private Integer terms;

    @Column(name = "note", nullable = false)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ClaimStatus status = ClaimStatus.DRAFT;

    /**
     * The number given when the claim was settled (approved; claims numbered before when opened keep theirs): FY&lt;yyyy&gt;-&lt;n&gt; (the next in the fiscal year of its
     * due-by, shared across the sheet tree; older claims may keep a plain 1, 2, ...), or with period
     * numbering &lt;period&gt;-&lt;n&gt; / X-&lt;n&gt;; none before settlement; a voided claim keeps the one it had.
     */
    @Column(name = "claim_number")
    private String number;

    /** With period numbering: the series the number was taken from (the period's name, or X); else null. */
    @Column(name = "number_series")
    private String numberSeries;

    /** With period numbering: the number's place in its series (1, 2, ...); else null. */
    @Column(name = "number_seq")
    private Long numberSeq;

    /** The due fixed when the claim was settled; null when not settled or settled with no rate (then live). */
    @Column(name = "settled_due", precision = 17, scale = 2)
    private BigDecimal settledDue;

    /** The user who opened the claim; null when it was never opened. */
    @Column(name = "opened_by")
    private String openedBy;

    /** The user who last edited the claim (its form or its row's amount); null when never edited. */
    @Column(name = "edited_by")
    private String editedBy;

    /** The bulk settle batch that settled the claim (or made it PENDING); null when none. */
    @Column(name = "settle_batch")
    private Long settleBatch;

    /** Whether the person's last statement bound this claim (it counted then). */
    @Column(name = "stated", nullable = false)
    private boolean stated;

    /** The sheet's today when the claim's current binding was made; null when unbound (or not known). */
    @Column(name = "stated_on")
    private LocalDate statedOn;

    /** The figure the claim was bound to by the last statement; null when unbound or n/a then. */
    @Column(name = "stated_due", precision = 17, scale = 2)
    private BigDecimal statedDue;

    /** For a correction (a negative amount): the number of the SETTLED claim it corrects; else null. */
    @Column(name = "corrects")
    private String corrects;

    /** The claim's place in the list, newest (highest) first; retaken when it moves to another person. */
    @Column(name = "listed", nullable = false)
    private long listed;

    /** The date an OPEN claim is deferred until (it is deferred while the sheet's today is before it); else null. */
    @Column(name = "deferred_until")
    private LocalDate deferredUntil;

    /** The last sheet-today a reminder was written for the claim; else null. */
    @Column(name = "reminded_on")
    private LocalDate remindedOn;

    /** Whether the claim has been escalated (once ever, by a reminder at least the escalation gap after the one before). */
    @Column(name = "escalated", nullable = false)
    private boolean escalated;

    /** Whether a steward set the due-by directly: it then stays as set, whatever holidays are added later. */
    @Column(name = "due_by_set", nullable = false)
    private boolean dueBySet;

    /** The sheet's today a steward waived the claim's late charge on; null when not waived. */
    @Column(name = "waived_on")
    private LocalDate waivedOn;

    /** The sheet's today the claim was held on; null when not held. A held OPEN or PENDING claim,
     * unbound by a statement, counts in no live due total (it stays in claimed), as a held person's claims do. */
    @Column(name = "held_on")
    private LocalDate heldOn;

    /** The user a steward assigned the claim's review to; null when never assigned. */
    @Column(name = "review_assignee")
    private String reviewAssignee;

    /** How many proofs the claim has: raised by one at a time. */
    @Column(name = "proofs", nullable = false)
    private int proofs;

    /** How many of the claim's proofs are photos; the rest are receipts. */
    @Column(name = "photo_proofs", nullable = false)
    private int photoProofs;

    /** For a claim split off another: the number of the claim it was split from; else null. */
    @Column(name = "split_from")
    private String splitFrom;

    /** Whether the claim was added while its period was soft-closed. */
    @Column(name = "late_entry", nullable = false)
    private boolean lateEntry;

    /** The claim's external reference; null when none. Unique on the sheet, regardless of case. */
    @Column(name = "ext_ref")
    private String ref;

    /** The claim's tags: trimmed, lower-cased, no repeats, sorted, comma separated; null when none. */
    @Column(name = "tags")
    private String tags;

    /** The claim's shares: &lt;person id&gt;:&lt;share&gt; in the order added, comma separated; null when none. */
    @Column(name = "shares")
    private String shares;

    /** The reason the claim was voided with, from the sheet's list; null when none was given. */
    @Column(name = "void_reason")
    private String voidReason;

    public String getVoidReason() {
        return voidReason;
    }

    public void setVoidReason(String voidReason) {
        this.voidReason = voidReason;
    }

    /** The claim's tags, sorted; empty when none. */
    public java.util.List<String> getTags() {
        return tags == null || tags.isEmpty() ? java.util.List.of() : java.util.List.of(tags.split(","));
    }

    /** Sets the claim's tags, already normalised and sorted. */
    public void setTags(java.util.List<String> tags) {
        this.tags = tags.isEmpty() ? null : String.join(",", tags);
    }

    public String getRef() {
        return ref;
    }

    public void setRef(String ref) {
        this.ref = ref;
    }

    protected Claim() {
    }

    public Claim(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note) {
        this.sheetId = sheetId;
        this.personId = personId;
        set(amount, date, note);
    }

    public void set(BigDecimal amount, LocalDate date, String note) {
        this.amount = amount;
        this.date = date;
        this.note = note;
    }

    public boolean isLateEntry() {
        return lateEntry;
    }

    public void setLateEntry(boolean lateEntry) {
        this.lateEntry = lateEntry;
    }

    public String getSplitFrom() {
        return splitFrom;
    }

    public void setSplitFrom(String splitFrom) {
        this.splitFrom = splitFrom;
    }

    /** Keeps the claim's date and note with a new amount. */
    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getCorrects() {
        return corrects;
    }

    /** Whether the claim corrects another claim; a correction is left out of claimed. */
    public boolean correctsAnother() {
        return corrects != null && !corrects.isBlank();
    }

    public void setCorrects(String corrects) {
        this.corrects = corrects;
    }

    /** Whether the claim is a correction: its amount is negative. */
    public boolean isCorrection() {
        return amount != null && amount.signum() < 0;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public long getListed() {
        return listed;
    }

    public void setListed(long listed) {
        this.listed = listed;
    }

    /** Moves the claim to another person: it loses any figure a statement bound it to. */
    public void reassign(Long personId) {
        this.personId = personId;
        unbind();
    }

    /** Moves the claim, as merged with its person, to another person: it keeps any figure a statement bound it to. */
    public void mergeInto(Long personId) {
        this.personId = personId;
    }

    /**
     * Moves the claim, as transferred with its person, to another sheet: it keeps any figure a
     * statement bound it to, and loses its reference, its settle batch, its edit lock and its number (it
     * takes the other sheet's next one, if it had one).
     */
    public void transferTo(String otherSheetId, Long personId) {
        this.sheetId = otherSheetId;
        this.personId = personId;
        this.ref = null;
        this.settleBatch = null;
        this.number = null;
        this.numberSeries = null;
        this.numberSeq = null;
        unlock();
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

    public void setDueBy(LocalDate dueBy) {
        this.dueBy = dueBy;
    }

    public boolean isDueBySet() {
        return dueBySet;
    }

    /** A steward sets the due-by directly: it stays as set from now on. */
    public void fixDueBy(LocalDate dueBy) {
        this.dueBy = dueBy;
        this.dueBySet = true;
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

    public ClaimStatus getStatus() {
        return status;
    }

    public void setStatus(ClaimStatus status) {
        this.status = status;
    }

    public String getNumber() {
        return number;
    }

    /** Numbers the claim from the sheet-wide sequence. */
    public void setNumber(long number) {
        this.number = Long.toString(number);
        this.numberSeries = null;
        this.numberSeq = null;
    }

    /** Numbers the claim within a series (a period's name, or X): &lt;series&gt;-&lt;seq&gt;. */
    public void setNumber(String series, long seq) {
        this.number = series + "-" + seq;
        this.numberSeries = series;
        this.numberSeq = seq;
    }

    /** With period numbering: the series the number was taken from; else null. */
    public String getNumberSeries() {
        return numberSeries;
    }

    public Long getNumberSeq() {
        return numberSeq;
    }

    /** Moves the claim to another date, keeping its due-by and any figure a statement bound it to. */
    public void redate(LocalDate date) {
        this.date = date;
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

    public Long getSettleBatch() {
        return settleBatch;
    }

    public void setSettleBatch(Long settleBatch) {
        this.settleBatch = settleBatch;
    }

    public String getEditedBy() {
        return editedBy;
    }

    public void setEditedBy(String editedBy) {
        this.editedBy = editedBy;
    }

    public boolean isStated() {
        return stated;
    }

    public BigDecimal getStatedDue() {
        return statedDue;
    }

    /**
     * Binds the claim to {@code figure} (null: n/a) on the sheet's {@code today}. A claim already
     * bound to that figure keeps the date its binding was made.
     */
    public void bind(BigDecimal figure, LocalDate today) {
        boolean same = stated && (statedDue == null ? figure == null
                : figure != null && statedDue.compareTo(figure) == 0);
        if (!same) {
            this.statedOn = today;
        }
        this.stated = true;
        this.statedDue = figure;
    }

    /** Leaves the claim unbound: its figure is live again. */
    public void unbind() {
        this.stated = false;
        this.statedDue = null;
        this.statedOn = null;
    }

    /**
     * Whether the claim was bound by a statement at the end of {@code day}: it is bound now, by a
     * binding made while the sheet's today was on or before the day.
     */
    public boolean statedAsOf(LocalDate day) {
        return stated && (statedOn == null || !statedOn.isAfter(day));
    }

    public LocalDate getRemindedOn() {
        return remindedOn;
    }

    public void setRemindedOn(LocalDate remindedOn) {
        this.remindedOn = remindedOn;
    }

    public LocalDate getWaivedOn() {
        return waivedOn;
    }

    public void setWaivedOn(LocalDate waivedOn) {
        this.waivedOn = waivedOn;
    }

    /** Whether the claim's late charge has been waived. */
    public boolean isWaived() {
        return waivedOn != null;
    }

    public String getReviewAssignee() {
        return reviewAssignee;
    }

    public void setReviewAssignee(String reviewAssignee) {
        this.reviewAssignee = reviewAssignee;
    }

    public LocalDate getHeldOn() {
        return heldOn;
    }

    public void setHeldOn(LocalDate heldOn) {
        this.heldOn = heldOn;
    }

    /** Whether the claim itself is held. */
    public boolean isHeld() {
        return heldOn != null;
    }

    /** Whether the claim had been held by the end of {@code day} (and still is). */
    public boolean heldBy(LocalDate day) {
        return heldOn != null && day != null && !heldOn.isAfter(day);
    }

    /** Whether the claim's late charge had been waived by the end of {@code day}. */
    public boolean waivedBy(LocalDate day) {
        return waivedOn != null && day != null && !waivedOn.isAfter(day);
    }

    public boolean isEscalated() {
        return escalated;
    }

    public void setEscalated(boolean escalated) {
        this.escalated = escalated;
    }

    public LocalDate getDeferredUntil() {
        return deferredUntil;
    }

    public void setDeferredUntil(LocalDate deferredUntil) {
        this.deferredUntil = deferredUntil;
    }

    public int getProofs() {
        return proofs;
    }

    /** How many of the claim's proofs are receipts. */
    public int getReceiptProofs() {
        return proofs - photoProofs;
    }

    /** How many of the claim's proofs are photos. */
    public int getPhotoProofs() {
        return photoProofs;
    }

    /** How many of the claim's proofs are of the kind (receipt or photo); 0 for any other. */
    public int proofsOfKind(String kind) {
        return switch (kind) {
            case "receipt" -> getReceiptProofs();
            case "photo" -> photoProofs;
            default -> 0;
        };
    }

    /** Raises the proofs count by one, a proof of the kind (photo, else a receipt). */
    public void addProof(String kind) {
        proofs++;
        if ("photo".equals(kind)) {
            photoProofs++;
        }
    }

    /**
     * Whether the claim is deferred on the sheet's {@code today}: it was deferred until a date after
     * today, it counts by its status (OPEN, PENDING or SETTLED: a claim settled while a statement
     * bound it keeps its deferral), and no statement binds it. A deferred claim counts in no total,
     * is not overdue, cannot be settled and is left unbound by a statement; from its date on it is
     * a claim like any other. A deferral of a bound claim takes effect only once the binding ends
     * (the statement is cancelled, or the next one leaves it unbound): until then it counts, can
     * be settled and is bound again by the next statement as any other.
     */
    public boolean isDeferredOn(LocalDate today) {
        return !stated && deferralPending(today);
    }

    /** Whether the claim was deferred at the end of {@code day}, by the binding it had then. */
    public boolean isDeferredAsOf(LocalDate day) {
        return !statedAsOf(day) && deferralPending(day);
    }

    /** Whether the claim carries a deferral until a date after {@code day}, by its status. */
    private boolean deferralPending(LocalDate day) {
        return counts() && deferredUntil != null && day != null && day.isBefore(deferredUntil);
    }

    /** Whether the claim counts toward every total: only OPEN, PENDING and SETTLED claims do. */
    public boolean counts() {
        return status.isOpen() || status == ClaimStatus.SETTLED;
    }

    /** Whether the figure the last statement bound it to holds: it is bound (PENDING like any other). */
    public boolean boundNow() {
        return stated;
    }

    /**
     * Whether the claim counts toward the live due totals (due-total, the sheet's totals, an
     * open period's total): it counts, and it is not an OPEN or PENDING claim, unbound by a
     * statement, whose person's retirement date is reached on
     * {@code today} (a hold, the person's or the claim's, leaves it counting); nor a claim deferred on the sheet's {@code today}.
     */
    public boolean countsLive(Person person, LocalDate today) {
        return counts() && !isDeferredOn(today)
                && !(status.isOpen() && !stated && person != null && person.isRetirementReachedOn(today));
    }

    /**
     * Whether the claim counts toward claimed (and the claimed-total): it counts, it is not deferred
     * on the sheet's {@code today}, and it is not an OPEN or PENDING claim, unbound by a statement,
     * whose person's retirement date is reached on {@code today}. A hold (the person's or the
     * claim's) does not take it out of any total.
     */
    public boolean countsClaimed(Person person, LocalDate today) {
        return counts() && !isDeferredOn(today)
                && !(status.isOpen() && !stated && person != null && person.isRetirementReachedOn(today));
    }

    /**
     * Whether the claim counted at the end of {@code day}, with {@code statusThen} the status it had
     * then (null: not yet added): that status counts (OPEN, PENDING or SETTLED), the claim is not
     * deferred on the day, and it is not an OPEN or PENDING claim, unbound by a statement then,
     * whose person's retirement, set by then, is reached on the day (a hold leaves it counting).
     */
    public boolean countsAsOf(ClaimStatus statusThen, Person person, LocalDate day) {
        return statusThen != null && (statusThen.isOpen() || statusThen == ClaimStatus.SETTLED)
                && !isDeferredAsOf(day)
                && !(statusThen.isOpen() && !statedAsOf(day) && person != null && person.isRetirementReachedAsOf(day));
    }

    /**
     * Whether the claim counts toward a period's total, taken by {@code statusAtEnd}, the status it
     * had at the end of the period's last day (null: not yet added then): that status counts (OPEN,
     * PENDING or SETTLED), the claim is not deferred on the sheet's {@code today}, and it is not, as
     * it was then and still is, an OPEN or PENDING claim, unbound by a statement, whose
     * person's retirement date is reached on {@code today} (a hold leaves it counting).
     */
    public boolean countsAtEnd(ClaimStatus statusAtEnd, Person person, LocalDate today) {
        return statusAtEnd != null && (statusAtEnd.isOpen() || statusAtEnd == ClaimStatus.SETTLED)
                && !isDeferredOn(today)
                && !(statusAtEnd.isOpen() && status.isOpen() && !stated && person != null
                        && person.isRetirementReachedOn(today));
    }

    /**
     * Whether the claim shows the due fixed when it was settled: it is SETTLED, or a settled claim
     * since voided (its frozen figure kept, though it counts in no total).
     */
    public boolean keepsSettledDue() {
        return settledDue != null && (status == ClaimStatus.SETTLED || status == ClaimStatus.VOID);
    }

    /** The user whose open editor locks the claim for everyone else; null when unlocked. */
    @Column(name = "locked_by")
    private String lockedBy;

    /** The sheet's today when the lock was taken: the lock holds only while that is still today. */
    @Column(name = "locked_on")
    private LocalDate lockedOn;

    /** The user holding the claim's edit lock on the sheet's {@code today}; null when none does. */
    public String lockHolderOn(LocalDate today) {
        return lockedBy != null && today.equals(lockedOn) ? lockedBy : null;
    }

    public void lock(String user, LocalDate today) {
        this.lockedBy = user;
        this.lockedOn = today;
    }

    public void unlock() {
        this.lockedBy = null;
        this.lockedOn = null;
    }

    /** One share of a claim: the person holding it and their percent (two decimals). */
    public record Share(long personId, BigDecimal share) {
    }

    /** The claim's shares, in the order added; empty when none. */
    public java.util.List<Share> getShares() {
        if (shares == null || shares.isEmpty()) {
            return java.util.List.of();
        }
        return java.util.Arrays.stream(shares.split(",")).map(s -> {
            String[] parts = s.split(":");
            return new Share(Long.parseLong(parts[0]), new BigDecimal(parts[1]));
        }).toList();
    }

    /** Adds a share to the claim. */
    public void addShare(long personId, BigDecimal share) {
        String entry = personId + ":" + share.setScale(2).toPlainString();
        shares = shares == null || shares.isEmpty() ? entry : shares + "," + entry;
    }
}
