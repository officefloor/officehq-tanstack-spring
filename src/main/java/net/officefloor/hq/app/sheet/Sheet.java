package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/** A sheet: the unit everything else in the app is kept under. */
@Entity
@Table(name = "sheet")
public class Sheet {

    @Id
    private String id;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's "today": every date decision and default date in the app uses this. */
    @Column(name = "today_date", nullable = false)
    private LocalDate today;

    /** The last claim number given out on this sheet (0 before any claim is opened). */
    @Column(name = "last_claim_number", nullable = false)
    private long lastClaimNumber;

    /** The last bulk-settle batch number on this sheet (0 before any batch). */
    @Column(name = "last_settle_batch", nullable = false)
    private int lastSettleBatch;






    /** The sheet's rounding policy date: a claim dated before it rounds half up, one dated on or
     *  after it half to even. Null (blank): the policy date is the sheet's today. */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** Claims opened on or after this date (by the sheet's today) are numbered within their period;
     *  null (blank): off, every claim takes the sheet-wide number. */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** The entry date: while set, the default date of a new claim in place of the sheet's today;
     *  null (blank): off. */
    @Column(name = "entry_date")
    private LocalDate entryDate;

    /** Grace days: on a change of today, an open period whose to-date plus these days is before the
     *  new today is closed; null (blank): off. */
    @Column(name = "grace_days")
    private Integer graceDays;

    /** The escalation gap in days; null when off. Not dated. */
    @Column(name = "escalate_after")
    private Integer escalateAfter;

    /** The review SLA in days; null when none. Not dated. */
    @Column(name = "review_sla")
    private Integer reviewSla;

    /** The pending SLA in days; null when none. Not dated. */
    @Column(name = "pending_sla")
    private Integer pendingSla;

    /** The most OPEN or PENDING claims a person may have; null when none. Not dated. */
    @Column(name = "max_open")
    private Integer maxOpen;

    /** The mid score threshold; null when blank. Not dated. */
    @Column(name = "score_mid")
    private Integer scoreMid;

    /** The high score threshold; null when blank. Not dated. */
    @Column(name = "score_high")
    private Integer scoreHigh;

    /** The score log switch: while on, changing today logs each person's score. Off by default. Not dated. */
    @Column(name = "score_log", nullable = false)
    private boolean scoreLog;

    /** The proof kinds, comma separated: while set, a claim above the proof threshold needs at least
     *  one proof of each before it is settled or approved; null when none. Not dated. */
    @Column(name = "proof_kinds", length = 100)
    private String proofKinds;

    /** The default grade: the grade a person added by the quick-add bar, or by an import line with a
     *  blank grade, takes; null (blank) means A. Not dated. */
    @Column(name = "default_grade", length = 3)
    private String defaultGrade;

    /** The fiscal year start month (1 to 12): a fiscal year runs twelve months from the first day of
     *  this month; 1 unless set. Not dated. */
    @Column(name = "fiscal_start_month", nullable = false)
    private int fiscalStartMonth = 1;

    /** The pot: shared out among the members of each balanced pool by their shares; null (blank):
     *  none. Not dated. */
    @Column(name = "pot", precision = 17, scale = 2)
    private java.math.BigDecimal pot;

    /** The alert threshold: a person whose due-total rises above it is alerted; null (blank): off. */
    @Column(name = "alert_threshold", precision = 17, scale = 2)
    private java.math.BigDecimal alertThreshold;

    /** The parent sheet's id: its rates stand in for a grade with none in force on a date here;
     *  null (blank): none. Not dated. */
    @Column(name = "parent_id")
    private String parentId;

    /** The id of the sheet this one was cloned from: its rates (and so on up its parents and
     *  source) stand in for a grade with none in force here nor on the parents; null: not a clone. */
    @Column(name = "cloned_from")
    private String clonedFrom;

    /** Whether the sheet is archived: everything on it stays visible, every change is refused. */
    @Column(name = "archived", nullable = false)
    private boolean archived;

    protected Sheet() {
    }

    public Sheet(String id, String createdBy) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
        this.today = LocalDate.now();
    }

    public String getId() {
        return id;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public LocalDate getToday() {
        // a read answered on a user's preview date sees that date as the sheet's today
        LocalDate preview = PreviewToday.of(id);
        return preview != null ? preview : today;
    }

    public void setToday(LocalDate today) {
        this.today = today;
    }

    public LocalDate getPolicyDate() {
        return policyDate;
    }

    public void setPolicyDate(LocalDate policyDate) {
        this.policyDate = policyDate;
    }

    /** The policy date in force: the one set, else the sheet's today. */
    public LocalDate policyDateInForce() {
        return policyDate != null ? policyDate : getToday();
    }

    public Integer getGraceDays() {
        return graceDays;
    }

    public void setGraceDays(Integer graceDays) {
        this.graceDays = graceDays;
    }

    public Integer getEscalateAfter() {
        return escalateAfter;
    }

    public void setEscalateAfter(Integer escalateAfter) {
        this.escalateAfter = escalateAfter;
    }

    public Integer getReviewSla() {
        return reviewSla;
    }

    public void setReviewSla(Integer reviewSla) {
        this.reviewSla = reviewSla;
    }

    public Integer getPendingSla() {
        return pendingSla;
    }

    public void setPendingSla(Integer pendingSla) {
        this.pendingSla = pendingSla;
    }

    public Integer getMaxOpen() {
        return maxOpen;
    }

    public void setMaxOpen(Integer maxOpen) {
        this.maxOpen = maxOpen;
    }

    public Integer getScoreMid() {
        return scoreMid;
    }

    public void setScoreMid(Integer scoreMid) {
        this.scoreMid = scoreMid;
    }

    public Integer getScoreHigh() {
        return scoreHigh;
    }

    public void setScoreHigh(Integer scoreHigh) {
        this.scoreHigh = scoreHigh;
    }

    public boolean isScoreLog() {
        return scoreLog;
    }

    public void setScoreLog(boolean scoreLog) {
        this.scoreLog = scoreLog;
    }

    public String getProofKinds() {
        return proofKinds;
    }

    public void setProofKinds(String proofKinds) {
        this.proofKinds = proofKinds;
    }

    public String getDefaultGrade() {
        return defaultGrade;
    }

    public void setDefaultGrade(String defaultGrade) {
        this.defaultGrade = defaultGrade;
    }

    public int getFiscalStartMonth() {
        return fiscalStartMonth;
    }

    public void setFiscalStartMonth(int fiscalStartMonth) {
        this.fiscalStartMonth = fiscalStartMonth;
    }

    public java.math.BigDecimal getPot() {
        return pot;
    }

    public java.math.BigDecimal getAlertThreshold() {
        return alertThreshold;
    }

    public void setAlertThreshold(java.math.BigDecimal alertThreshold) {
        this.alertThreshold = alertThreshold;
    }

    public void setPot(java.math.BigDecimal pot) {
        this.pot = pot;
    }

    public String getParentId() {
        return parentId;
    }

    public String getClonedFrom() {
        return clonedFrom;
    }

    public void setParentId(String parentId) {
        this.parentId = parentId;
    }

    public boolean isArchived() {
        return archived;
    }

    public void archive() {
        this.archived = true;
    }

    public LocalDate getPeriodNumberingFrom() {
        return periodNumberingFrom;
    }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) {
        this.periodNumberingFrom = periodNumberingFrom;
    }

    /** Whether a claim opened now is numbered within its period: the setting is a date and the
     *  sheet's today is on or after it. */
    public boolean numbersByPeriod() {
        return periodNumberingFrom != null && !getToday().isBefore(periodNumberingFrom);
    }

    public LocalDate getEntryDate() {
        return entryDate;
    }

    public void setEntryDate(LocalDate entryDate) {
        this.entryDate = entryDate;
    }

    /** The default date of a new claim: the entry date while set, else the sheet's today. */
    public LocalDate claimDefaultDate() {
        return entryDate != null ? entryDate : getToday();
    }

    /** The last sheet-wide claim number given out on this sheet (0 before any). */
    public long getLastClaimNumber() {
        return lastClaimNumber;
    }

    /** Record the sheet-wide claim number just given out on this sheet. */
    public void setLastClaimNumber(long lastClaimNumber) {
        this.lastClaimNumber = lastClaimNumber;
    }

    /** Give out the sheet's next claim number. */
    public long nextClaimNumber() {
        return ++lastClaimNumber;
    }

    /** The last bulk-settle batch number (0 before any batch). */
    public int getLastSettleBatch() {
        return lastSettleBatch;
    }

    /** Record that a batch with this number settled a claim (numbers never go back). */
    public void recordSettleBatch(int batch) {
        lastSettleBatch = Math.max(lastSettleBatch, batch);
    }

    /** A copy of this sheet's own settings for a clone with id `toId`, made by `user`: its today,
     *  policy date, period numbering from-date, entry date, grace days, fiscal start month, pot, alert threshold and parent; it
     *  records this sheet as the one it was cloned from. Not archived,
     *  and its claim numbers and settle batches start afresh. */
    public Sheet cloneTo(String toId, String user) {
        Sheet s = new Sheet(toId, user);
        s.today = today;
        s.policyDate = policyDate;
        s.periodNumberingFrom = periodNumberingFrom;
        s.entryDate = entryDate;
        s.graceDays = graceDays;
        s.escalateAfter = escalateAfter;
        s.reviewSla = reviewSla;
        s.pendingSla = pendingSla;
        s.maxOpen = maxOpen;
        s.scoreMid = scoreMid;
        s.scoreHigh = scoreHigh;
        s.scoreLog = scoreLog;
        s.proofKinds = proofKinds;
        s.defaultGrade = defaultGrade;
        s.fiscalStartMonth = fiscalStartMonth;
        s.pot = pot;
        s.alertThreshold = alertThreshold;
        s.parentId = parentId;
        s.clonedFrom = id;
        return s;
    }
}
