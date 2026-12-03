package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A sheet, identified by the id a person types. Everything else is kept per sheet; its dated
 * settings (the floor, the terms, ...) are in {@link SheetSettings}.
 */
@Entity
@Table(name = "sheet")
public class Sheet {

    @Id
    private String id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's "today": every date decision and default date on the sheet uses it. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The last claim number given on this sheet (0 when none yet); numbers are never reused. */
    @Column(name = "last_claim_number", nullable = false)
    private long lastClaimNumber;

    /** The last bulk settle batch number on this sheet (0 when none yet). */
    @Column(name = "last_settle_batch", nullable = false)
    private long lastSettleBatch;

    /** The rounding policy date: a claim dated before it rounds half up, on or after it half to even; null: the sheet's today. */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** Period numbering from: on or after this date (the sheet's today) a claim opened is numbered within its period; null: off. */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** The entry date: while set, the default date of a new claim in place of the sheet's today; null: off. */
    @Column(name = "entry_date")
    private LocalDate entryDate;

    /** The proof kinds (not dated): a comma separated list of receipt and photo; while set, a claim
     *  above the proof threshold needs a proof of each kind; null: none. */
    @Column(name = "proof_kinds")
    private String proofKinds;

    /** The pot (two decimals, not dated): each balanced pool shares it out; null: none. */
    @Column(name = "pot", precision = 15, scale = 2)
    private BigDecimal pot;

    /** Archived: everything stays visible and every change is refused. */
    @Column(name = "archived", nullable = false)
    private boolean archived;

    protected Sheet() {
    }

    public Sheet(String id, Instant createdAt, LocalDate today) {
        this.id = id;
        this.createdAt = createdAt;
        this.today = today;
    }

    public String getId() {
        return id;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public LocalDate getToday() {
        return today;
    }

    public void setToday(LocalDate today) {
        this.today = today;
    }

    /** Takes the sheet's next claim number: one more than the last one given. */
    public long takeClaimNumber() {
        return ++lastClaimNumber;
    }

    /** The last claim number this sheet gave (0: none yet). */
    public long getLastClaimNumber() {
        return lastClaimNumber;
    }

    /** Records the last claim number this sheet gave. */
    public void setLastClaimNumber(long lastClaimNumber) {
        this.lastClaimNumber = lastClaimNumber;
    }

    /** Takes the sheet's next settle batch number: one more than the last one given. */
    public long takeSettleBatch() {
        return ++lastSettleBatch;
    }

    public long getLastSettleBatch() {
        return lastSettleBatch;
    }

    public LocalDate getPolicyDate() {
        return policyDate;
    }

    public void setPolicyDate(LocalDate policyDate) {
        this.policyDate = policyDate;
    }

    /** The policy date in force: the one set, or the sheet's today when blank. */
    public LocalDate policyDateInForce() {
        return policyDate == null ? today : policyDate;
    }

    public LocalDate getPeriodNumberingFrom() {
        return periodNumberingFrom;
    }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) {
        this.periodNumberingFrom = periodNumberingFrom;
    }

    /** Whether a claim opened now is numbered within its period: the setting is a date and today is on or after it. */
    public boolean numbersByPeriod() {
        return periodNumberingFrom != null && !today.isBefore(periodNumberingFrom);
    }

    public LocalDate getEntryDate() {
        return entryDate;
    }

    public void setEntryDate(LocalDate entryDate) {
        this.entryDate = entryDate;
    }

    public String getProofKinds() {
        return proofKinds;
    }

    public void setProofKinds(String proofKinds) {
        this.proofKinds = proofKinds;
    }

    public BigDecimal getPot() {
        return pot;
    }

    public void setPot(BigDecimal pot) {
        this.pot = pot;
    }

    /** The default date of a new claim: the entry date while set, else the sheet's today. */
    public LocalDate defaultClaimDate() {
        return entryDate == null ? today : entryDate;
    }

    public boolean isArchived() {
        return archived;
    }

    public void archive() {
        this.archived = true;
    }
}
