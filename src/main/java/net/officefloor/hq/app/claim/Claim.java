package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.history.HistoryListener;

/** A claim made by a person on a sheet: an amount, a date and a note. */
@Entity
@EntityListeners(HistoryListener.class)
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

    /** The claim's number as shown, given when it is settled (or approved) and kept if it is voided; none before that (claims numbered when opened, before this, keep their numbers):
     *  a sheet-wide number (1, 2, ... before fiscal-year numbering; FY2026-1, ... since) or, under period numbering, a period number (P1-1, X-1). */
    @Column(name = "claim_number")
    private String number;

    /** For a period number, the sequence it was given in: the period's name, or X for no period. */
    @Column(name = "number_series")
    private String numberSeries;

    /** For a period number, its place in {@link #numberSeries} (from 1). */
    @Column(name = "number_seq")
    private Long numberSeq;

    /** The due fixed when the claim was settled; null while it is live (not settled, or settled with no rate). */
    @Column(name = "settled_due", precision = 14, scale = 2)
    private BigDecimal settledDue;

    /** The user who opened the claim, kept when it is voided; null for a draft. */
    @Column(name = "opened_by", length = 200)
    private String openedBy;

    /** The user who last edited the claim (its form or its row's amount entry); null when never edited. */
    @Column(name = "edited_by", length = 200)
    private String editedBy;

    /** Whether the person's last statement bound this claim to {@link #statedDue}. */
    @Column(name = "stated", nullable = false)
    private boolean stated;

    /** The figure the last statement bound this claim to; null when it had none (no rate). */
    @Column(name = "stated_due", precision = 14, scale = 2)
    private BigDecimal statedDue;

    /** The late charge the last statement bound this claim to (as shown then); null when not bound
     *  or bound with no figure. */
    @Column(name = "stated_late", precision = 14, scale = 2)
    private BigDecimal statedLate;

    /** For a correction (a negative amount), the number of the settled claim it corrects; else null. */
    @Column(name = "corrects")
    private String corrects;

    /** The claim's place in the list: claims are listed newest first by this (descending). A new
     *  claim, and a claim moved to another person, takes the next value of the sheet's sequence. */
    @Column(name = "due_by", nullable = false)
    private LocalDate dueBy;

    @Column(name = "list_seq", nullable = false)
    private Long listSeq;

    /** Whether a steward set the due-by directly: it then stays as set, a holiday added later does not move it. */
    @Column(name = "due_by_set", nullable = false)
    private boolean dueBySet;

    /** The terms (in business days) the claim's due-by was fixed with; it is worked out again with
     *  these when a holiday is added. */
    @Column(name = "terms")
    private Integer terms;

    /** The date an OPEN claim is deferred until; null when it was never deferred. */
    @Column(name = "deferred_until")
    private LocalDate deferredUntil;

    /** How many proofs the claim has been given. */
    @Column(name = "proofs", nullable = false)
    private int proofs;

    /** How many of the claim's proofs are photos; the rest are receipts. */
    @Column(name = "proof_photos", nullable = false)
    private int proofPhotos;

    /** For a claim split off another, the number of the claim it was split from; else null. */
    @Column(name = "split_from")
    private String splitFrom;

    /** The user whose open editor locks the claim for everyone else; null when it is not locked. */
    @Column(name = "locked_by", length = 200)
    private String lockedBy;

    /** The bulk-settle batch that settled the claim (to SETTLED or PENDING); null when it was not settled by one. */
    @Column(name = "settle_batch")
    private Long settleBatch;

    /** Whether a steward waived the claim's late charge: it then bears none, whatever its overdue state. */
    @Column(name = "waived", nullable = false)
    private boolean waived;

    /** Whether the claim is held: while open and not bound by a statement it counts in no live total. */
    @Column(name = "held", nullable = false)
    private boolean held;

    /** Whether the claim was added while its period was soft-closed. */
    @Column(name = "late_entry", nullable = false)
    private boolean lateEntry;

    /** The last sheet-today a reminder was written for the claim; null when never reminded. */
    @Column(name = "reminded_on")
    private LocalDate remindedOn;

    /** The user a steward assigned the claim to while in REVIEW; null when never assigned. */
    @Column(name = "review_assignee", length = 200)
    private String reviewAssignee;

    /** Whether the claim was ever escalated (a claim is escalated at most once). */
    @Column(name = "escalated", nullable = false)
    private boolean escalated;

    /** The claim's external reference, unique on its sheet without regard to case; null for none. */
    @Column(name = "ref", length = 200)
    private String ref;

    /** The claim's tags: trimmed, lower-cased, without repeats, sorted and comma separated; null for none. */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** The reason the claim was voided with, from the sheet's list; null when voided without one or not void. */
    /** When the claim was added (see {@link net.officefloor.hq.app.rate.Stamp}); null for a claim
     *  added before claims were stamped, which counts as added before every forward-only rate. */
    @Column(name = "added_stamp")
    private Long addedStamp;

    @Column(name = "void_reason", length = 200)
    private String voidReason;

    /** The people the claim is shared with and their shares, in the order shared:
     *  "personId:share,..." (shares with two decimals); null for none. */
    @Column(name = "shares", length = 4000)
    private String shares;

    protected Claim() {
    }

    /** A holder of a part of a claim: the person and their share (a percent, two decimals). */
    public record Share(long personId, BigDecimal share) {
    }

    /** The claim's holders, in the order they were given their shares. */
    public java.util.List<Share> getShareList() {
        if (shares == null || shares.isBlank()) {
            return java.util.List.of();
        }
        java.util.List<Share> out = new java.util.ArrayList<>();
        for (String part : shares.split(",")) {
            String[] kv = part.split(":");
            out.add(new Share(Long.parseLong(kv[0]), new BigDecimal(kv[1]).setScale(2)));
        }
        return out;
    }

    /** Give a person a share of the claim, after its other holders. */
    public void addShare(long personId, BigDecimal share) {
        String entry = personId + ":" + share.setScale(2).toPlainString();
        shares = shares == null || shares.isBlank() ? entry : shares + "," + entry;
    }

    public String getShares() {
        return shares;
    }

    public void setShares(String shares) {
        this.shares = shares;
    }

    /** A holder's part of a due: the due times the share divided by 100, rounded half to even. */
    public static BigDecimal partOf(BigDecimal due, BigDecimal share) {
        return due.multiply(share).divide(BigDecimal.valueOf(100)).setScale(2, java.math.RoundingMode.HALF_EVEN);
    }

    /**
     * Each holder's part of the claim (by person id, in the order shared). A settled claim keeps its
     * parts as frozen: each holder's part of its frozen due ({@link #partOf}). Otherwise a holder's
     * part is the claim's amount times their share / 100, times the rate of the holder's own grade
     * in force on the claim's date ({@code holderRate}), / 100, rounded {@code rounding}; null when
     * their grade has no rate (the part is then 0.00, and no figure of theirs).
     */
    public java.util.Map<Long, BigDecimal> parts(BigDecimal due,
            java.util.function.Function<Long, java.util.Optional<net.officefloor.hq.app.rate.Rate>> holderRate,
            java.math.RoundingMode rounding) {
        java.util.Map<Long, BigDecimal> out = new java.util.LinkedHashMap<>();
        for (Share s : getShareList()) {
            if (settledDue != null) {
                out.put(s.personId(), partOf(due, s.share()));
            } else {
                BigDecimal held = amount.multiply(s.share()).movePointLeft(2);
                out.put(s.personId(), holderRate.apply(s.personId()).map(r -> r.dueOn(held, rounding)).orElse(null));
            }
        }
        return out;
    }

    /** The part of a due its own person keeps: the due less every holder's part (see {@link #parts}). */
    public static BigDecimal ownPart(BigDecimal due, java.util.Map<Long, BigDecimal> parts) {
        BigDecimal own = due;
        for (BigDecimal part : parts.values()) {
            if (part != null) {
                own = own.subtract(part);
            }
        }
        return own;
    }

    public String getVoidReason() {
        return voidReason;
    }

    public void setVoidReason(String voidReason) {
        this.voidReason = voidReason;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }

    public String getRef() {
        return ref;
    }

    public void setRef(String ref) {
        this.ref = ref;
    }

    public boolean isEscalated() {
        return escalated;
    }

    public void setEscalated(boolean escalated) {
        this.escalated = escalated;
    }

    public LocalDate getRemindedOn() {
        return remindedOn;
    }

    public void setRemindedOn(LocalDate remindedOn) {
        this.remindedOn = remindedOn;
    }

    public boolean isWaived() {
        return waived;
    }

    public void setWaived(boolean waived) {
        this.waived = waived;
    }

    public String getReviewAssignee() {
        return reviewAssignee;
    }

    public void setReviewAssignee(String reviewAssignee) {
        this.reviewAssignee = reviewAssignee;
    }

    public boolean isHeld() {
        return held;
    }

    public void setHeld(boolean held) {
        this.held = held;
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

    public String getSplitFrom() {
        return splitFrom;
    }

    public void setSplitFrom(String splitFrom) {
        this.splitFrom = splitFrom;
    }

    public Claim(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.date = date;
        this.note = note;
        this.addedStamp = net.officefloor.hq.app.rate.Stamp.next();
    }

    /** When the claim was added; null when it was added before claims were stamped. */
    public Long getAddedStamp() {
        return addedStamp;
    }

    /** Keep the stamp of the claim this one copies (a cloned sheet's claims were added when theirs were). */
    public void setAddedStamp(Long addedStamp) {
        this.addedStamp = addedStamp;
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

    /** Move the claim to another person, listed as their newest claim ({@code listSeq}). */
    public void moveTo(Long personId, long listSeq) {
        this.personId = personId;
        this.listSeq = listSeq;
    }

    /** The claim's due-by, fixed when it was created. */
    public LocalDate getDueBy() {
        return dueBy;
    }

    public void setDueBy(LocalDate dueBy) {
        this.dueBy = dueBy;
    }

    public boolean isDueBySet() {
        return dueBySet;
    }

    public void setDueBySet(boolean dueBySet) {
        this.dueBySet = dueBySet;
    }

    public Integer getTerms() {
        return terms;
    }

    public void setTerms(Integer terms) {
        this.terms = terms;
    }

    public Long getListSeq() {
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

    /** Give the claim a sheet-wide number. */
    public void setNumber(long number) {
        this.number = Long.toString(number);
        this.numberSeries = null;
        this.numberSeq = null;
    }

    /** Give the claim a sheet-wide number within a fiscal year: shown as FY<year>-<number>. */
    public void setFiscalNumber(int year, long number) {
        this.number = "FY" + year + "-" + number;
        this.numberSeries = null;
        this.numberSeq = null;
    }

    /** Give the claim a number within a series (a period's name, or X): shown as series-seq. */
    public void setPeriodNumber(String series, long seq) {
        this.number = series + "-" + seq;
        this.numberSeries = series;
        this.numberSeq = seq;
    }

    public String getNumberSeries() {
        return numberSeries;
    }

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

    /** The day the claim rounds by: a correction's is the date of the claim it corrects (looked up
     *  by number among its person's claims), any other claim's its own date. */
    public LocalDate roundingDay(java.util.function.Function<String, java.util.Optional<LocalDate>> dateOfNumber) {
        return corrects == null ? date : dateOfNumber.apply(corrects).orElse(date);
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

    /** The late charge the last statement bound this claim to; null when none was bound. */
    public BigDecimal getStatedLate() {
        return statedLate;
    }

    /** Bind the claim to a statement's figure, its late charge left to follow the sheet's today. */
    public void bind(BigDecimal due) {
        bind(due, null);
    }

    /** Bind the claim to a statement's figure and the late charge it bore as shown then. */
    public void bind(BigDecimal due, BigDecimal late) {
        this.stated = true;
        this.statedDue = due;
        this.statedLate = due == null ? null : late;
    }

    /** Leave the claim unbound: its figure is live again. */
    public void unbind() {
        this.stated = false;
        this.statedDue = null;
        this.statedLate = null;
    }

    public LocalDate getDeferredUntil() {
        return deferredUntil;
    }

    public void setDeferredUntil(LocalDate deferredUntil) {
        this.deferredUntil = deferredUntil;
    }

    /** Whether the claim is deferred on a day: a deferred-until date after that day, and not bound
     *  by a statement (a claim settled while bound is deferred too once the binding ends). Such a claim counts in no total, is not overdue, cannot be settled
     *  and is left unbound by a statement; from its deferred-until date on it is an OPEN claim like
     *  any other. A claim a statement has bound stays in the totals while bound: its deferral takes
     *  effect only once the binding ends (the statement is cancelled, or a later one leaves it unbound). */
    public boolean isDeferredOn(LocalDate today) {
        return !stated && deferredUntil != null && today != null && today.isBefore(deferredUntil);
    }

    public int getProofs() {
        return proofs;
    }

    public void setProofs(int proofs) {
        this.proofs = proofs;
    }

    public int getProofPhotos() {
        return proofPhotos;
    }

    public void setProofPhotos(int proofPhotos) {
        this.proofPhotos = proofPhotos;
    }

    /** How many of the claim's proofs are receipts. */
    public int getProofReceipts() {
        return proofs - proofPhotos;
    }

    /** How many of the claim's proofs are of a kind (receipt or photo). */
    public int proofsOfKind(String kind) {
        return switch (kind) {
            case PROOF_PHOTO -> proofPhotos;
            case PROOF_RECEIPT -> getProofReceipts();
            default -> 0;
        };
    }

    /** The proof kinds: a proof is a receipt unless it is a photo. */
    public static final String PROOF_RECEIPT = "receipt";
    public static final String PROOF_PHOTO = "photo";
    public static final java.util.List<String> PROOF_KINDS = java.util.List.of(PROOF_RECEIPT, PROOF_PHOTO);

    /** Raise the claim's proofs count by one, of a kind (receipt or photo). */
    public void addProof(String kind) {
        if (PROOF_PHOTO.equals(kind)) {
            proofPhotos++;
        }
        addProof();
    }

    /** Raise the claim's proofs count by one (a receipt). */
    public void addProof() {
        proofs++;
    }

    public Long getSettleBatch() {
        return settleBatch;
    }

    public void setSettleBatch(Long settleBatch) {
        this.settleBatch = settleBatch;
    }
}
