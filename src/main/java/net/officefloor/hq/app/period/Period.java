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
import java.util.LinkedHashMap;
import java.util.Map;

/** A named span of a sheet's dates, from and to inclusive. A sheet's periods never overlap. */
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

    @Column(name = "closed", nullable = false)
    private boolean closed;

    /** Whether a closed period is only soft-closed: its figures are fixed, but its claims may change. */
    @Column(name = "soft", nullable = false)
    private boolean soft;

    /** Whether a steward has locked the period: a locked period cannot be reopened. */
    @Column(name = "locked", nullable = false)
    private boolean locked;

    /** The due-total fixed when the period was closed; null while open. */
    @Column(name = "closed_total")
    private BigDecimal closedTotal;

    /** Each person's due-total for the period, fixed when it was closed (by person id); empty while open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_total", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "total", nullable = false)
    private Map<Long, BigDecimal> closedPersonTotals = new LinkedHashMap<>();

    /** Each person's carried figure for the period, fixed when it was closed (by person id); empty while open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_carried", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "carried", nullable = false)
    private Map<Long, BigDecimal> closedPersonCarried = new LinkedHashMap<>();

    /** Each person's opening balance for the period (by person id), added to their carried figure; none is 0.00. */
    /** Each pool member's cut (by member key) fixed when the period closed; empty while open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_pool_cut", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "member_key")
    @Column(name = "cut", nullable = false)
    private Map<String, BigDecimal> closedPoolCuts = new LinkedHashMap<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_opening", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "amount", nullable = false)
    private Map<Long, BigDecimal> openings = new LinkedHashMap<>();

    /** The most OPEN or PENDING claims each person may have in the period; null for no cap. */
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
        this.name = name;
        this.from = from;
        this.to = to;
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

    public Integer getCap() {
        return cap;
    }

    /** Whether this period shares at least one date with the span from..to (inclusive). */
    public boolean overlaps(LocalDate otherFrom, LocalDate otherTo) {
        return !from.isAfter(otherTo) && !otherFrom.isAfter(to);
    }

    public boolean isClosed() {
        return closed;
    }

    public boolean isSoft() {
        return closed && soft;
    }

    /** Whether the period is closed outright (not soft-closed): no claim whose due-by is in it may change. */
    public boolean isHardClosed() {
        return closed && !soft;
    }

    public boolean isLocked() {
        return locked;
    }

    /** Lock (or unlock) the period; false when it is already in that state. */
    public boolean setLocked(boolean lock) {
        if (locked == lock) {
            return false;
        }
        locked = lock;
        return true;
    }

    public BigDecimal getClosedTotal() {
        return closedTotal;
    }

    public Map<Long, BigDecimal> getClosedPersonTotals() {
        return closedPersonTotals;
    }

    public Map<Long, BigDecimal> getClosedPersonCarried() {
        return closedPersonCarried;
    }

    public Map<String, BigDecimal> getClosedPoolCuts() {
        return closedPoolCuts;
    }

    public Map<Long, BigDecimal> getOpenings() {
        return openings;
    }

    /** A person's opening balance for the period; 0.00 when none was set. */
    public BigDecimal openingOf(Long personId) {
        return openings.getOrDefault(personId, BigDecimal.ZERO.setScale(2));
    }

    /** Add an amount to a person's opening balance for the period. */
    public void addOpening(Long personId, BigDecimal amount) {
        openings.put(personId, openingOf(personId).add(amount).setScale(2));
    }

    /**
     * Close the period (soft-close when {@code softly}), fixing its due-total and each person's
     * due-total and carried figure, and each pool member's cut, afresh;
     * false when it is already closed outright, or already soft-closed and asked to soft-close again.
     */
    public boolean close(BigDecimal total, Map<Long, BigDecimal> personTotals, Map<Long, BigDecimal> personCarried,
            Map<String, BigDecimal> poolCuts, boolean softly) {
        if (closed && (!soft || softly)) {
            return false;
        }
        closed = true;
        soft = softly;
        closedTotal = total;
        closedPersonTotals.clear();
        closedPersonTotals.putAll(personTotals);
        closedPersonCarried.clear();
        closedPersonCarried.putAll(personCarried);
        closedPoolCuts.clear();
        closedPoolCuts.putAll(poolCuts);
        return true;
    }

    /**
     * Fold one person's figures into another's, as a merge does: the merged person's fixed due-total
     * and carried figure, and opening balance, are added to the other's; false when they had none.
     */
    public boolean mergePerson(Long fromId, Long intoId) {
        boolean changed = fold(closedPersonTotals, fromId, intoId);
        changed |= fold(closedPersonCarried, fromId, intoId);
        changed |= fold(openings, fromId, intoId);
        return changed;
    }

    private static boolean fold(Map<Long, BigDecimal> figures, Long fromId, Long intoId) {
        BigDecimal theirs = figures.remove(fromId);
        if (theirs == null) {
            return false;
        }
        figures.merge(intoId, theirs, BigDecimal::add);
        return true;
    }

    /** Reopen the period, making its due-total live again; false when it is not closed. */
    public boolean reopen() {
        if (!closed) {
            return false;
        }
        closed = false;
        soft = false;
        closedTotal = null;
        closedPersonTotals.clear();
        closedPersonCarried.clear();
        closedPoolCuts.clear();
        return true;
    }

    /** Whether a date falls inside this period (inclusive). */
    public boolean contains(LocalDate date) {
        return !date.isBefore(from) && !date.isAfter(to);
    }
}
