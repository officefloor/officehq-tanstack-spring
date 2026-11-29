package net.officefloor.hq.app.periods;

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

/** A period of a sheet: a name unique on the sheet, and a from and to date, both inclusive. */
@Entity
@Table(name = "period")
public class Period {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "to_date", nullable = false)
    private LocalDate to;

    @Column(name = "closed", nullable = false)
    private boolean closed;

    /** Soft-closed: its figures are fixed (as for a close) but claims dated inside it can still change. */
    @Column(name = "soft_closed", nullable = false)
    private boolean softClosed;

    /** Locked by a steward: while locked the period cannot be reopened. */
    @Column(name = "locked", nullable = false)
    private boolean locked;

    /** The due-total fixed when the period was closed; null while it is open. */
    @Column(name = "closed_total", precision = 14, scale = 2)
    private BigDecimal closedTotal;

    /** Each person's due-total for the period, fixed when it was closed (by person id); empty while it is open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_total", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "total", precision = 14, scale = 2)
    private Map<Long, BigDecimal> closedFigures = new HashMap<>();

    /** Each person's carried figure for the period, fixed when it was closed (by person id); empty while it is open. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_carried", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "carried", precision = 14, scale = 2)
    private Map<Long, BigDecimal> closedCarried = new HashMap<>();

    /** Each person's opening balance for the period (by person id): pasted amounts, added to their carried figure. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_opening", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "opening", precision = 14, scale = 2)
    private Map<Long, BigDecimal> openings = new HashMap<>();

    /** The most OPEN or PENDING claims a person may have in the period (by due-by); null for no cap. */
    @Column(name = "open_cap")
    private Integer cap;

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
    public boolean isLocked() { return locked; }
    public void setLocked(boolean locked) { this.locked = locked; }
    /** Whether its figures are fixed: closed, or soft-closed. */
    public boolean isFixed() { return closed || softClosed; }
    public BigDecimal getClosedTotal() { return closedTotal; }
    public Map<Long, BigDecimal> getClosedFigures() { return closedFigures; }
    public Map<Long, BigDecimal> getClosedCarried() { return closedCarried; }
    public Map<Long, BigDecimal> getOpenings() { return openings; }

    /** Add {@code amount} to the person's opening balance for the period. */
    public void addOpening(long personId, BigDecimal amount) {
        openings.merge(personId, amount, BigDecimal::add);
        openings.replaceAll((k, v) -> v.setScale(2));
    }

    /** Close the period, fixing each person's due-total for it (by person id) and its own, their sum, and each
     *  person's carried figure for it. */
    public void close(Map<Long, BigDecimal> figures, Map<Long, BigDecimal> carried) {
        fixFigures(figures, carried);
        this.closed = true;
        this.softClosed = false;
    }

    /** Soft-close the period, fixing its figures as {@link #close} does while claims dated inside it stay changeable. */
    public void softClose(Map<Long, BigDecimal> figures, Map<Long, BigDecimal> carried) {
        fixFigures(figures, carried);
        this.closed = false;
        this.softClosed = true;
    }

    private void fixFigures(Map<Long, BigDecimal> figures, Map<Long, BigDecimal> carried) {
        this.closedFigures.clear();
        this.closedFigures.putAll(figures);
        this.closedCarried.clear();
        this.closedCarried.putAll(carried);
        this.closedTotal = figures.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);
    }

    /** Reopen the period: its due-total is live again. */
    public void reopen() {
        this.closed = false;
        this.softClosed = false;
        this.closedTotal = null;
        this.closedFigures.clear();
        this.closedCarried.clear();
    }

    /** Whether {@code date} falls in this period, from and to inclusive. */
    public boolean contains(LocalDate date) {
        return !date.isBefore(from) && !date.isAfter(to);
    }

    /** Whether this period shares any day with {@code from}..{@code to}. */
    public boolean overlaps(LocalDate from, LocalDate to) {
        return !this.from.isAfter(to) && !from.isAfter(this.to);
    }
}
