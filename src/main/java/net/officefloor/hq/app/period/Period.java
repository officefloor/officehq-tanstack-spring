package net.officefloor.hq.app.period;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/** One of the sheet's periods: a name and a from and to date, both inclusive. */
@Entity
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
    private LocalDate from;

    @Column(name = "to_date", nullable = false)
    private LocalDate to;

    /** Whether the period is closed: its due-total is fixed and its claims can no longer change. */
    @Column(name = "closed", nullable = false)
    private boolean closed;

    /**
     * Whether the period is soft-closed: its due-total and each person's are fixed, as for a close,
     * but claims dated inside it can still change. Never both closed and soft-closed.
     */
    @Column(name = "soft_closed", nullable = false)
    private boolean softClosed;

    /** The due-total fixed when the period was closed or soft-closed; null while it is open. */
    @Column(name = "closed_total", precision = 16, scale = 2)
    private BigDecimal closedTotal;

    /** Each person's due-total for the period (by person id), fixed when it was closed; empty while open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_total", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "total", precision = 16, scale = 2, nullable = false)
    private Map<Long, BigDecimal> personTotals = new HashMap<>();

    /** Each person's carried figure for the period (by person id), fixed when it was closed or soft-closed; empty while open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_carried", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "carried", precision = 16, scale = 2, nullable = false)
    private Map<Long, BigDecimal> personCarried = new HashMap<>();

    /**
     * Each person's opening balance for the period (by person id): pasted amounts, added to what is
     * carried into it. Kept through closes and reopens.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_opening", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "opening", precision = 16, scale = 2, nullable = false)
    private Map<Long, BigDecimal> personOpening = new HashMap<>();

    /**
     * Each pool member's cut (by member key: see {@link net.officefloor.hq.app.pool.PoolService#memberKey}),
     * fixed as it stood when the period was closed or soft-closed; a member with no cut then has no entry.
     * Empty while open.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_pool_cut", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "member_key")
    @Column(name = "cut", precision = 16, scale = 2, nullable = false)
    private Map<String, BigDecimal> poolCuts = new HashMap<>();

    /** The most open (OPEN or PENDING) claims a person may have in the period; null for no cap. */
    @Column(name = "claim_cap")
    private Integer cap;

    /** Whether a steward has locked the period: a locked period cannot be reopened. */
    @Column(name = "locked", nullable = false)
    private boolean locked;

    protected Period() {}

    public Period(String sheetId, String name, LocalDate from, LocalDate to) {
        this.sheetId = sheetId;
        this.name = name;
        this.from = from;
        this.to = to;
    }

    public Period(String sheetId, String name, LocalDate from, LocalDate to, Integer cap) {
        this(sheetId, name, from, to);
        this.cap = cap;
    }

    public Long getId() { return id; }

    public Integer getCap() { return cap; }

    public String getSheetId() { return sheetId; }

    public String getName() { return name; }

    public LocalDate getFrom() { return from; }

    public LocalDate getTo() { return to; }

    public boolean isClosed() { return closed; }

    public boolean isSoftClosed() { return softClosed; }

    /** Whether the period's figures are fixed: it is closed or soft-closed. */
    public boolean isFixed() { return closed || softClosed; }

    public boolean isLocked() { return locked; }

    public void setLocked(boolean locked) { this.locked = locked; }

    public BigDecimal getClosedTotal() { return closedTotal; }

    public Map<Long, BigDecimal> getPersonTotals() { return personTotals; }

    public Map<Long, BigDecimal> getPersonCarried() { return personCarried; }

    public Map<Long, BigDecimal> getPersonOpening() { return personOpening; }

    public Map<String, BigDecimal> getPoolCuts() { return poolCuts; }

    /** Fixes each pool member's cut for the period (by member key). */
    public void fixPoolCuts(Map<String, BigDecimal> cuts) {
        this.poolCuts.clear();
        this.poolCuts.putAll(cuts);
    }

    /** Adds the amount to the person's opening balance for the period. */
    public void addOpening(Long personId, BigDecimal amount) {
        this.personOpening.merge(personId, amount, BigDecimal::add);
    }

    /** Takes back an amount added to a person's opening balance for the period; none left: none kept. */
    public void takeOpening(Long personId, BigDecimal amount) {
        BigDecimal left = this.personOpening.getOrDefault(personId, BigDecimal.ZERO).subtract(amount);
        if (left.signum() == 0) this.personOpening.remove(personId);
        else this.personOpening.put(personId, left);
    }

    /** Fixes each person's carried figure for the period (by person id). */
    public void fixCarried(Map<Long, BigDecimal> carried) {
        this.personCarried.clear();
        this.personCarried.putAll(carried);
    }

    /** Closes the period, fixing its due-total and each person's (by person id). */
    public void close(BigDecimal total, Map<Long, BigDecimal> perPerson) {
        this.closed = true;
        this.softClosed = false;
        this.closedTotal = total;
        this.personTotals.clear();
        this.personTotals.putAll(perPerson);
    }

    /** Soft-closes the period, fixing its due-total and each person's (by person id); its claims can still change. */
    public void softClose(BigDecimal total, Map<Long, BigDecimal> perPerson) {
        this.closed = false;
        this.softClosed = true;
        this.closedTotal = total;
        this.personTotals.clear();
        this.personTotals.putAll(perPerson);
    }

    /**
     * Hands person {@code fromId}'s figures for the period (fixed due-total, carried and opening
     * balance) to person {@code intoId}, added to theirs, as a merge does.
     */
    public void mergePerson(Long fromId, Long intoId) {
        mergeEntry(personTotals, fromId, intoId);
        mergeEntry(personCarried, fromId, intoId);
        mergeEntry(personOpening, fromId, intoId);
    }

    private static void mergeEntry(Map<Long, BigDecimal> figures, Long fromId, Long intoId) {
        BigDecimal moved = figures.remove(fromId);
        if (moved != null) figures.merge(intoId, moved, BigDecimal::add);
    }

    /** Reopens the period: its due-total is live again. */
    public void reopen() {
        this.closed = false;
        this.softClosed = false;
        this.closedTotal = null;
        this.personTotals.clear();
        this.personCarried.clear();
        this.poolCuts.clear();
    }

    /** Whether the date falls in the period (both ends included). */
    public boolean contains(LocalDate date) {
        return date != null && !date.isBefore(from) && !date.isAfter(to);
    }

    /** Whether the two periods share a day. */
    public boolean overlaps(LocalDate otherFrom, LocalDate otherTo) {
        return !otherFrom.isAfter(to) && !otherTo.isBefore(from);
    }
}
