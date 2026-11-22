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

    /** The sheet's today: the date every date-dependent rule and default date uses. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The last claim number given out on the sheet; 0 before the first claim is opened. */
    @Column(name = "last_claim_number", nullable = false)
    private int lastClaimNumber;

    /**
     * The sheet's policy date: a claim dated before it rounds half up, on or after it half to even.
     * Null (blank) means the sheet's today.
     */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /**
     * Period numbering from this date: while the sheet's today is on or after it, a claim opened is
     * numbered within its period. Null (blank) means off.
     */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /**
     * Grace days: when the sheet's today changes, every open period whose to-date plus these days
     * is before the new today is closed. Null (blank) means off.
     */
    @Column(name = "grace_days")
    private Integer graceDays;

    /** The month (1 to 12) a fiscal year starts in; 1 unless set. Not dated. */
    @Column(name = "fiscal_start_month", nullable = false)
    private int fiscalStartMonth = 1;

    /**
     * Entry date: while set, the default date of a new claim in place of the sheet's today. Null
     * (blank) means off.
     */
    @Column(name = "entry_date")
    private LocalDate entryDate;

    /** The pot, shared among the members of each balanced pool by share. Null (blank) means none. */
    @Column(name = "pot", precision = 14, scale = 2)
    private java.math.BigDecimal pot;

    /** The alert threshold: a person whose due-total crosses above it writes ALERT. Null (blank) means off. */
    @Column(name = "alert_threshold", precision = 14, scale = 2)
    private java.math.BigDecimal alertThreshold;

    /** The proof kinds: a comma separated list of kinds a claim above the proof threshold needs a
     *  proof of each before it is settled or approved. Null (blank) means none. Not dated. */
    @Column(name = "proof_kinds", length = 100)
    private String proofKinds;

    /** The default grade a quick-added person, or an imported line with a blank grade, takes. Null
     *  (blank) means A. Not dated. */
    @Column(name = "default_grade", length = 1)
    private String defaultGrade;

    /** The escalation gap in days: reminding a claim last reminded at least this many days before
     *  today escalates it. Null (blank) means off. Not dated. */
    @Column(name = "escalate_after")
    private Integer escalateAfter;

    /** The review SLA in days: a REVIEW claim whose review day plus this is before today is late.
     *  Null (blank) means none. Not dated. */
    @Column(name = "review_sla")
    private Integer reviewSla;

    /** The pending SLA in days: a PENDING claim whose pending day plus this is before today is late.
     *  Null (blank) means none. Not dated. */
    @Column(name = "pending_sla")
    private Integer pendingSla;

    /** The most OPEN or PENDING claims a person may hold: opening one more is refused.
     *  Null (blank) means none. Not dated. */
    @Column(name = "max_open")
    private Integer maxOpen;

    /** The score threshold for MID: a score at or above it shows MID (while both thresholds are set).
     *  Null (blank) means unset. Not dated. */
    @Column(name = "score_mid")
    private Integer scoreMid;

    /** The score threshold for HIGH: a score at or above it shows HIGH (while both thresholds are set).
     *  Null (blank) means unset. Not dated. */
    @Column(name = "score_high")
    private Integer scoreHigh;

    /** The score log switch: while on, each change of today writes a SCORE line per person. Not dated. */
    @Column(name = "score_log", nullable = false)
    private boolean scoreLog;

    /** The parent sheet's id: a grade with no rate in force on a date uses the parent's. Null (blank) means none. */
    @Column(name = "parent_id")
    private String parentId;

    /** The sheet this one was cloned from: a grade with no rate in force on a date on this sheet nor on
     *  its parents uses the source's. Null when the sheet is not a clone. */
    @Column(name = "clone_source_id")
    private String cloneSourceId;

    /** The number of the sheet's last settle batch (a bulk settle that settled a claim); 0 before the first. */
    @Column(name = "last_settle_batch", nullable = false)
    private int lastSettleBatch;

    /** Whether the sheet is archived: everything stays visible and every change is refused. */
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

    /**
     * A clone of the sheet under another id, started by the user: its today and its settings (policy
     * date, period numbering, grace days, entry date, pot, parent). Its own claim numbering and
     * settle batches start afresh; it is not archived.
     */
    public Sheet cloneAs(String id, String user) {
        Sheet s = new Sheet(id, user);
        s.today = today;
        s.policyDate = policyDate;
        s.periodNumberingFrom = periodNumberingFrom;
        s.graceDays = graceDays;
        s.fiscalStartMonth = fiscalStartMonth;
        s.entryDate = entryDate;
        s.pot = pot;
        s.alertThreshold = alertThreshold;
        s.proofKinds = proofKinds;
        s.defaultGrade = defaultGrade;
        s.escalateAfter = escalateAfter;
        s.reviewSla = reviewSla;
        s.pendingSla = pendingSla;
        s.maxOpen = maxOpen;
        s.scoreMid = scoreMid;
        s.scoreHigh = scoreHigh;
        s.scoreLog = scoreLog;
        s.parentId = parentId;
        s.cloneSourceId = this.id;
        return s;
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
        return today;
    }

    public void setToday(LocalDate today) {
        this.today = today;
    }

    public LocalDate getPeriodNumberingFrom() {
        return periodNumberingFrom;
    }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) {
        this.periodNumberingFrom = periodNumberingFrom;
    }

    /** Whether a claim opened now is numbered within its period. */
    public boolean numbersByPeriod() {
        return periodNumberingFrom != null && !today.isBefore(periodNumberingFrom);
    }

    public Integer getEscalateAfter() {
        return escalateAfter;
    }

    public void setEscalateAfter(Integer escalateAfter) {
        this.escalateAfter = escalateAfter;
    }

    public Integer getMaxOpen() {
        return maxOpen;
    }

    public void setMaxOpen(Integer maxOpen) {
        this.maxOpen = maxOpen;
    }

    public Integer getPendingSla() {
        return pendingSla;
    }

    public void setPendingSla(Integer pendingSla) {
        this.pendingSla = pendingSla;
    }

    public Integer getReviewSla() {
        return reviewSla;
    }

    public void setReviewSla(Integer reviewSla) {
        this.reviewSla = reviewSla;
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

    public Integer getGraceDays() {
        return graceDays;
    }

    public void setGraceDays(Integer graceDays) {
        this.graceDays = graceDays;
    }

    public int getFiscalStartMonth() {
        return fiscalStartMonth;
    }

    public void setFiscalStartMonth(int fiscalStartMonth) {
        this.fiscalStartMonth = fiscalStartMonth;
    }

    /** The name of the fiscal year the date falls in: FY and the calendar year of that year's first day. */
    public static String fiscalYearOf(LocalDate date, int startMonth) {
        int year = date.getMonthValue() >= startMonth ? date.getYear() : date.getYear() - 1;
        return "FY" + year;
    }

    public LocalDate getEntryDate() {
        return entryDate;
    }

    public void setEntryDate(LocalDate entryDate) {
        this.entryDate = entryDate;
    }

    public java.math.BigDecimal getPot() {
        return pot;
    }

    public void setPot(java.math.BigDecimal pot) {
        this.pot = pot;
    }

    public java.math.BigDecimal getAlertThreshold() {
        return alertThreshold;
    }

    public void setAlertThreshold(java.math.BigDecimal alertThreshold) {
        this.alertThreshold = alertThreshold;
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

    public String getParentId() {
        return parentId;
    }

    public void setParentId(String parentId) {
        this.parentId = parentId;
    }

    public String getCloneSourceId() {
        return cloneSourceId;
    }

    /** The default date of a new claim: the entry date when set, else the sheet's today. */
    public LocalDate claimDateDefault() {
        return entryDate != null ? entryDate : today;
    }

    public LocalDate getPolicyDate() {
        return policyDate;
    }

    public void setPolicyDate(LocalDate policyDate) {
        this.policyDate = policyDate;
    }

    /** The policy date in force: the one set, else the sheet's today. */
    public LocalDate policyDateInForce() {
        return policyDate != null ? policyDate : today;
    }

    public boolean isArchived() {
        return archived;
    }

    public void archive() {
        this.archived = true;
    }

    /** Gives out the sheet's next settle batch number. */
    public int nextSettleBatch() {
        return ++lastSettleBatch;
    }

    /** The number of the sheet's last settle batch; 0 when there has been none. */
    public int getLastSettleBatch() {
        return lastSettleBatch;
    }

    /** Gives out the sheet's next claim number. */
    public int nextClaimNumber() {
        return ++lastClaimNumber;
    }

    /** The last claim number given out on the sheet; 0 before the first. */
    public int getLastClaimNumber() {
        return lastClaimNumber;
    }

    /** Gives out the number after the one given, as the sheet's last claim number. */
    public int giveClaimNumberAfter(int last) {
        lastClaimNumber = Math.max(lastClaimNumber, last) + 1;
        return lastClaimNumber;
    }
}
