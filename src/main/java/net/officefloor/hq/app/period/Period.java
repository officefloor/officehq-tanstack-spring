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
import java.util.Map;
import java.util.TreeMap;

/** A sheet's period: a name unique on the sheet and a from and to date, both inclusive. Periods of
 *  a sheet never overlap, so a claim belongs to the one whose dates contain its due-by, or to none. */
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
    private LocalDate fromDate;

    @Column(name = "to_date", nullable = false)
    private LocalDate toDate;

    /** Whether the period is closed: no claim due by a day in it may change. */
    @Column(name = "closed", nullable = false)
    private boolean closed;

    /** Whether the period is soft-closed: its figures are fixed (as for a close) but claims dated
     *  in it may still change. Never set together with closed. */
    @Column(name = "soft_closed", nullable = false)
    private boolean softClosed;

    /** Whether the period is locked (by a steward): it cannot be reopened while locked. */
    @Column(name = "locked", nullable = false)
    private boolean locked;

    /** The due-total fixed when the period was closed or soft-closed; none while open. */
    @Column(name = "closed_total", precision = 14, scale = 2)
    private BigDecimal closedTotal;

    /** Each person's due-total for the period, fixed when it was closed (by person id); empty while
     *  open. A person missing from it (added after the close) has 0.00. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_total", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "total", nullable = false, precision = 14, scale = 2)
    private Map<Long, BigDecimal> personTotals = new TreeMap<>();

    /** Each person's carried figure for the period, fixed when it was closed or soft-closed (by
     *  person id); empty while open. A person missing from it (added after the close) has 0.00. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_carried", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "carried", nullable = false, precision = 14, scale = 2)
    private Map<Long, BigDecimal> personCarried = new TreeMap<>();

    /** Each person's opening balance for the period (by person id): the sum of the amounts pasted
     *  for them, added to their carried figure. Kept through a close and a reopen. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_opening", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private Map<Long, BigDecimal> personOpening = new TreeMap<>();

    /** The most OPEN or PENDING claims due by a day in it a person may have; null: no cap. */
    @Column(name = "claim_cap")
    private Integer cap;

    protected Period() {}

    public Period(String sheetId, String name, LocalDate fromDate, LocalDate toDate) {
        this.sheetId = sheetId;
        this.name = name;
        this.fromDate = fromDate;
        this.toDate = toDate;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public String getName() { return name; }

    public LocalDate getFromDate() { return fromDate; }

    public LocalDate getToDate() { return toDate; }

    public Integer getCap() { return cap; }

    public void setCap(Integer cap) { this.cap = cap; }

    public boolean isClosed() { return closed; }

    public boolean isSoftClosed() { return softClosed; }

    public boolean isLocked() { return locked; }

    public void setLocked(boolean locked) { this.locked = locked; }

    /** Whether the period's figures are fixed: it is closed or soft-closed. */
    public boolean isFixed() { return closed || softClosed; }

    public BigDecimal getClosedTotal() { return closedTotal; }

    public Map<Long, BigDecimal> getPersonTotals() { return personTotals; }

    public Map<Long, BigDecimal> getPersonCarried() { return personCarried; }

    public Map<Long, BigDecimal> getPersonOpening() { return personOpening; }

    /** Adds the amount to the person's opening balance for the period. */
    public void addOpening(Long personId, BigDecimal amount) {
        this.personOpening.merge(personId, amount.setScale(2), BigDecimal::add);
    }

    /** Fixes each person's carried figure for the period (on a close or soft-close). */
    public void fixCarried(Map<Long, BigDecimal> byPerson) {
        this.personCarried.clear();
        this.personCarried.putAll(byPerson);
    }

    /** Closes the period, fixing each person's due-total for it and its own: their sum. */
    public void close(Map<Long, BigDecimal> byPerson) {
        this.closed = true;
        this.softClosed = false;
        fix(byPerson);
    }

    /** Soft-closes the period, fixing the figures as a close does, while claims in it may still change. */
    public void softClose(Map<Long, BigDecimal> byPerson) {
        this.closed = false;
        this.softClosed = true;
        fix(byPerson);
    }

    private void fix(Map<Long, BigDecimal> byPerson) {
        this.personTotals.clear();
        this.personTotals.putAll(byPerson);
        this.closedTotal = byPerson.values().stream().reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    /** Reopens the period: its due-total is live again. */
    public void reopen() {
        this.closed = false;
        this.softClosed = false;
        this.closedTotal = null;
        this.personTotals.clear();
        this.personCarried.clear();
    }

    /** Whether the date (inclusive) falls inside the period. */
    public boolean contains(LocalDate date) {
        return !date.isBefore(fromDate) && !date.isAfter(toDate);
    }
}
