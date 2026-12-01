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
import java.util.Locale;
import java.util.Map;

/** A sheet's period: a name unique on the sheet, from a date to a date, both inclusive. */
@Entity
@Table(name = "period")
public class Period {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(nullable = false)
    private String name;

    @Column(name = "name_key", nullable = false)
    private String nameKey;

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "to_date", nullable = false)
    private LocalDate to;

    /** Whether the period is closed: no claim dated inside it can change. */
    @Column(nullable = false)
    private boolean closed;

    /** Whether the period is soft-closed: its figures are fixed, but claims dated inside it can still change. */
    @Column(name = "soft_closed", nullable = false)
    private boolean softClosed;

    /** Whether the period is locked by a steward: it cannot be reopened while locked. */
    @Column(nullable = false)
    private boolean locked;

    /** The due-total fixed when the period was closed or soft-closed; null while open. */
    @Column(name = "closed_total")
    private BigDecimal closedTotal;

    /** Each person's due-total for the period (by person id), fixed when it was closed; empty while open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_total", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "total", nullable = false)
    private Map<Long, BigDecimal> closedPersonTotals = new HashMap<>();

    /** Each person's carried figure for the period (by person id), fixed when it was closed or soft-closed;
     *  empty while open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_carried", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "carried", nullable = false)
    private Map<Long, BigDecimal> closedPersonCarried = new HashMap<>();

    /** Each pool member's cut, fixed when the period was closed or soft-closed; empty while open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_pool_cut", joinColumns = @JoinColumn(name = "period_id"))
    private java.util.List<PeriodPoolCut> closedPoolCuts = new java.util.ArrayList<>();

    /** The most OPEN or PENDING claims a person may have in the period (a whole number of at least 1);
     *  null for no cap. */
    @Column(name = "claim_cap")
    private Integer cap;

    protected Period() {
    }

    public Period(String sheetId, String name, LocalDate from, LocalDate to, Integer cap) {
        this(sheetId, name, from, to);
        this.cap = cap;
    }

    public Period(String sheetId, String name, LocalDate from, LocalDate to) {
        this.sheetId = sheetId;
        this.name = name.trim();
        this.nameKey = keyOf(name);
        this.from = from;
        this.to = to;
    }

    /** The key a name is compared by: trimmed and lower-cased. */
    public static String keyOf(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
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

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    /** The most OPEN or PENDING claims a person may have in the period; null for no cap. */
    public Integer getCap() {
        return cap;
    }

    public boolean isClosed() {
        return closed;
    }

    public boolean isSoftClosed() {
        return softClosed;
    }

    public boolean isLocked() {
        return locked;
    }

    /** Lock the period, so it cannot be reopened; refused when already locked. */
    public void lock() {
        if (locked) {
            throw new PeriodClosedException("The period " + name + " is already locked");
        }
        locked = true;
    }

    /** Unlock the period; refused when not locked. */
    public void unlock() {
        if (!locked) {
            throw new PeriodClosedException("The period " + name + " is not locked");
        }
        locked = false;
    }

    public BigDecimal getClosedTotal() {
        return closedTotal;
    }

    /** Each person's due-total for the period (by person id), fixed when it was closed; empty while open. */
    public Map<Long, BigDecimal> getClosedPersonTotals() {
        return closedPersonTotals;
    }

    /** Each person's carried figure for the period (by person id), fixed when it was closed; empty while open. */
    public Map<Long, BigDecimal> getClosedPersonCarried() {
        return closedPersonCarried;
    }

    /** Each pool member's cut, fixed when the period was closed or soft-closed; empty while open. */
    public java.util.List<PeriodPoolCut> getClosedPoolCuts() {
        return closedPoolCuts;
    }

    /** Fix each pool member's cut as it stands now (replacing any fixed before); called on a close or soft-close. */
    public void fixPoolCuts(java.util.List<PeriodPoolCut> cuts) {
        closedPoolCuts.clear();
        closedPoolCuts.addAll(cuts);
    }

    /** Close the period (a soft-closed one too), fixing each person's due-total for it (by person id)
     *  and the period's due-total, their sum, afresh; refused when already closed. */
    public void close(Map<Long, BigDecimal> personTotals, Map<Long, BigDecimal> personCarried) {
        if (closed) {
            throw new PeriodClosedException("The period " + name + " is already closed");
        }
        closed = true;
        softClosed = false;
        fix(personTotals, personCarried);
    }

    /** Soft-close an open period, fixing its figures as a close does while claims dated inside it can
     *  still change; refused when already closed or soft-closed. */
    public void softClose(Map<Long, BigDecimal> personTotals, Map<Long, BigDecimal> personCarried) {
        if (closed || softClosed) {
            throw new PeriodClosedException("The period " + name + " is already closed");
        }
        softClosed = true;
        fix(personTotals, personCarried);
    }

    private void fix(Map<Long, BigDecimal> personTotals, Map<Long, BigDecimal> personCarried) {
        closedPersonCarried.clear();
        personCarried.forEach((person, carried) -> closedPersonCarried.put(person, carried.setScale(2)));
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        closedPersonTotals.clear();
        for (Map.Entry<Long, BigDecimal> e : personTotals.entrySet()) {
            BigDecimal total = e.getValue().setScale(2);
            closedPersonTotals.put(e.getKey(), total);
            sum = sum.add(total);
        }
        closedTotal = sum;
    }

    /** Fold a merged person's fixed figures (due-total and carried) into the person they were merged
     *  into; the period's due-total is unchanged. A no-op for a period not closed or soft-closed. */
    public void mergePerson(Long fromId, Long intoId) {
        BigDecimal total = closedPersonTotals.remove(fromId);
        if (total != null) {
            closedPersonTotals.merge(intoId, total, BigDecimal::add);
        }
        BigDecimal carried = closedPersonCarried.remove(fromId);
        if (carried != null) {
            closedPersonCarried.merge(intoId, carried, BigDecimal::add);
        }
    }

    /** Reopen a closed or soft-closed period, making its due-total live again; refused when neither,
     *  or when the period is locked. */
    public void reopen() {
        if (locked) {
            throw new PeriodClosedException("The period " + name + " is locked");
        }
        if (!closed && !softClosed) {
            throw new PeriodClosedException("The period " + name + " is not closed");
        }
        closed = false;
        softClosed = false;
        closedTotal = null;
        closedPersonTotals.clear();
        closedPersonCarried.clear();
        closedPoolCuts.clear();
    }

    /** Whether the period's dates share any day with from..to (inclusive). */
    public boolean overlaps(LocalDate otherFrom, LocalDate otherTo) {
        return !from.isAfter(otherTo) && !otherFrom.isAfter(to);
    }

    /** Whether the date falls in the period. */
    public boolean contains(LocalDate date) {
        return !date.isBefore(from) && !date.isAfter(to);
    }
}
