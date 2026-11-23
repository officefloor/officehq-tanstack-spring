package net.officefloor.hq.app.period;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import net.officefloor.hq.app.history.HistoryListener;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** A named stretch of days on a sheet, from and to inclusive. */
@Entity
@EntityListeners(HistoryListener.class)
@Table(name = "period")
public class Period {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "from_date", nullable = false)
    private LocalDate fromDate;

    @Column(name = "to_date", nullable = false)
    private LocalDate toDate;

    /** The due-total fixed when the period was closed; null while it is open. */
    @Column(name = "closed_total", precision = 14, scale = 2)
    private BigDecimal closedTotal;

    /** Each person's due-total for the period, fixed when it was closed; empty while it is open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_total", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "total", precision = 14, scale = 2)
    private Map<Long, BigDecimal> personTotals = new LinkedHashMap<>();

    /** Each person's carried figure for the period, fixed when it was closed; empty while it is open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_carried", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "carried", precision = 14, scale = 2)
    private Map<Long, BigDecimal> personCarried = new LinkedHashMap<>();

    /** Each pool (or crew) member's cut for the period, fixed when it was closed, by who the member
     *  is (its pool and the person or pool in it); a member with no cut then is absent. Empty while open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_pool_cut", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "member_key")
    @Column(name = "cut", precision = 14, scale = 2)
    private Map<String, BigDecimal> poolCuts = new LinkedHashMap<>();

    /** Each person's opening balance for the period (pasted amounts added together), counted in their
     *  carried figure; kept when the period closes or reopens. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_opening", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "opening", precision = 14, scale = 2)
    private Map<Long, BigDecimal> personOpenings = new LinkedHashMap<>();

    /** Whether the period is soft-closed: its figures are fixed but its claims may still change. */
    @Column(name = "soft_closed", nullable = false)
    private boolean softClosed;

    /** Whether a steward has locked the period: while locked it cannot be reopened. */
    @Column(name = "locked", nullable = false)
    private boolean locked;

    /** The most OPEN or PENDING claims a person may have in the period (at least 1); null for no cap. */
    @Column(name = "claim_cap")
    private Integer claimCap;

    protected Period() {
    }

    public Period(String sheetId, String name, LocalDate fromDate, LocalDate toDate) {
        this.sheetId = sheetId;
        this.name = name;
        this.fromDate = fromDate;
        this.toDate = toDate;
    }

    public boolean isLocked() {
        return locked;
    }

    public void setLocked(boolean locked) {
        this.locked = locked;
    }

    public Integer getClaimCap() {
        return claimCap;
    }

    public void setClaimCap(Integer claimCap) {
        this.claimCap = claimCap;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getName() {
        return name;
    }

    public LocalDate getFromDate() {
        return fromDate;
    }

    public LocalDate getToDate() {
        return toDate;
    }

    public BigDecimal getClosedTotal() {
        return closedTotal;
    }

    /** Whether the period is (fully) closed: its claims may no longer change. */
    public boolean isClosed() {
        return closedTotal != null && !softClosed;
    }

    /** Whether the period is soft-closed: its figures are fixed, its claims may still change. */
    public boolean isSoftClosed() {
        return softClosed;
    }

    public Map<Long, BigDecimal> getPersonTotals() {
        return personTotals;
    }

    public Map<Long, BigDecimal> getPersonCarried() {
        return personCarried;
    }

    public Map<String, BigDecimal> getPoolCuts() {
        return poolCuts;
    }

    /** Fix each pool member's cut for the period as it stands now (null cuts are left out). */
    public void fixPoolCuts(Map<String, BigDecimal> cuts) {
        this.poolCuts.clear();
        cuts.forEach((k, v) -> {
            if (v != null) {
                this.poolCuts.put(k, v);
            }
        });
    }

    public Map<Long, BigDecimal> getPersonOpenings() {
        return personOpenings;
    }

    /** Add an amount to a person's opening balance for the period. */
    public void addOpening(Long personId, BigDecimal amount) {
        personOpenings.merge(personId, amount.setScale(2), BigDecimal::add);
    }

    /** Close the period, fixing each person's due-total for it; its own due-total is their sum. */
    public void close(Map<Long, BigDecimal> totals) {
        this.personTotals.clear();
        this.personTotals.putAll(totals);
        this.closedTotal = totals.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);
        this.softClosed = false;
    }

    /** Close the period as {@link #close(Map)} does, also fixing each person's carried figure for it. */
    public void close(Map<Long, BigDecimal> totals, Map<Long, BigDecimal> carried) {
        close(totals);
        this.personCarried.clear();
        this.personCarried.putAll(carried);
    }

    /** Soft-close the period: fix the figures as {@link #close} does, but leave its claims changeable. */
    public void softClose(Map<Long, BigDecimal> totals, Map<Long, BigDecimal> carried) {
        close(totals, carried);
        this.softClosed = true;
    }

    /** Reopen the period: its due-total is live again. */
    public void reopen() {
        this.closedTotal = null;
        this.softClosed = false;
        this.personTotals.clear();
        this.personCarried.clear();
        this.poolCuts.clear();
    }

    /** Whether a day falls inside this period. */
    public boolean contains(LocalDate day) {
        return !day.isBefore(fromDate) && !day.isAfter(toDate);
    }

    /** Whether this period shares at least one day with the inclusive range {@code from}..{@code to}. */
    public boolean overlaps(LocalDate from, LocalDate to) {
        return !fromDate.isAfter(to) && !toDate.isBefore(from);
    }
}
