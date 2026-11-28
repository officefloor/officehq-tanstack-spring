package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A sheet, chosen by its id. Everything else in the app is kept per sheet. Its dated settings (the
 * floor, the late percent, the terms, the clerk limit, the cap) are kept as {@link SheetSetting}s.
 */
@Entity
@Table(name = "sheet")
public class Sheet {

    @Id
    private String id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's today: the date every date-dependent decision on this sheet uses. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The last claim number given out on this sheet (0 before the first claim is opened). */
    @Column(name = "last_claim_number", nullable = false)
    private long lastClaimNumber;

    /**
     * The policy date: a claim dated before it rounds half up, one dated on or after it rounds half to
     * even; none: the policy date is the sheet's today.
     */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /**
     * Period numbering from: while set and the sheet's today is on or after it, a claim opened is
     * numbered within its period; none: off.
     */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** The number of the sheet's last bulk settle batch (0 before the first). */
    @Column(name = "last_settle_batch", nullable = false)
    private long lastSettleBatch;

    /** Whether the sheet is archived: everything stays visible and every change is refused. */
    @Column(name = "archived", nullable = false)
    private boolean archived;

    /** The parent sheet's id: a grade with no rate in force here takes the parent's; none: no parent. */
    @Column(name = "parent_id")
    private String parent;

    /** The sheet this one was cloned from; none: not a clone. */
    @Column(name = "cloned_from")
    private String clonedFrom;

    protected Sheet() {
    }

    public Sheet(String id) {
        this.id = id;
        this.createdAt = Instant.now();
        this.today = LocalDate.now();
    }

    /** Take another sheet's today, policy date, period numbering from-date and parent (for a clone), remembering it as
     * the sheet cloned from. */
    public void cloneFrom(Sheet other) {
        this.today = other.today;
        this.policyDate = other.policyDate;
        this.periodNumberingFrom = other.periodNumberingFrom;
        this.parent = other.parent;
        this.clonedFrom = other.id;
    }

    /** The sheet this one was cloned from; none: not a clone. */
    public String getClonedFrom() {
        return clonedFrom;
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

    public boolean isArchived() {
        return archived;
    }

    public void archive() {
        this.archived = true;
    }

    /** The number of the sheet's last bulk settle batch; 0 when there has been none. */
    public long getLastSettleBatch() {
        return lastSettleBatch;
    }

    /** Give out the next bulk settle batch number on this sheet. */
    public long takeNextSettleBatch() {
        return ++lastSettleBatch;
    }

    /** Give out the next claim number on this sheet. */
    public long takeNextClaimNumber() {
        return ++lastClaimNumber;
    }

    /** The last sheet-wide claim number this sheet gave out (0: none yet). */
    public long getLastClaimNumber() {
        return lastClaimNumber;
    }

    /**
     * Give out the next number of a sequence shared with other sheets: the one after the larger of
     * this sheet's last number and {@code lastInTree}, the last given anywhere else in the tree.
     */
    public long takeNextClaimNumberAfter(long lastInTree) {
        lastClaimNumber = Math.max(lastClaimNumber, lastInTree) + 1;
        return lastClaimNumber;
    }

    public LocalDate getPolicyDate() {
        return policyDate;
    }

    public void setPolicyDate(LocalDate policyDate) {
        this.policyDate = policyDate;
    }

    public LocalDate getPeriodNumberingFrom() {
        return periodNumberingFrom;
    }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) {
        this.periodNumberingFrom = periodNumberingFrom;
    }

    /** Whether period numbering is in force: its from-date set and the sheet's today on or after it. */
    public boolean periodNumberingInForce() {
        return periodNumberingFrom != null && !today.isBefore(periodNumberingFrom);
    }

    /** The policy date in force: the one set, else the sheet's today. */
    public LocalDate effectivePolicyDate() {
        return policyDate != null ? policyDate : today;
    }

    /** The parent sheet's id; none: no parent. */
    public String getParent() {
        return parent;
    }

    public void setParent(String parent) {
        this.parent = parent;
    }
}
