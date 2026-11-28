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

/** A period of a sheet: a name and a from and to date, both inclusive. */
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

    @Column(name = "closed", nullable = false)
    private boolean closed;

    /** Whether the close is a soft one: figures fixed, but its claims may still change. */
    @Column(name = "soft", nullable = false)
    private boolean soft;

    /** Whether a steward has locked the period: a locked period cannot be reopened. */
    @Column(name = "locked", nullable = false)
    private boolean locked;

    /** The most open (OPEN or PENDING) claims a person may have in the period; null: no cap. */
    @Column(name = "claim_cap")
    private Integer cap;

    @Column(name = "closed_total")
    private BigDecimal closedTotal;

    /** Each person's due-total for the period, fixed when it was closed (empty while open). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_total", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "total", nullable = false)
    private Map<Long, BigDecimal> personTotals = new LinkedHashMap<>();

    /** Each person's carried figure for the period, fixed when it was closed (empty while open). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_carried", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "carried", nullable = false)
    private Map<Long, BigDecimal> personCarried = new LinkedHashMap<>();

    /** Each person's opening balance for the period, added to their carried figure for it. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_person_opening", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "amount", nullable = false)
    private Map<Long, BigDecimal> personOpenings = new LinkedHashMap<>();

    /** Whether each pool member's cut for the period was fixed when it was closed (false while open). */
    @Column(name = "cuts_fixed", nullable = false)
    private boolean cutsFixed;

    /** Each pool member's cut for the period (by its key in the sheet's pools), fixed when it was closed. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_pool_cut", joinColumns = @JoinColumn(name = "period_id"))
    @MapKeyColumn(name = "member_key")
    @Column(name = "cut", nullable = false)
    private Map<String, BigDecimal> poolCuts = new LinkedHashMap<>();

    protected Period() {
    }

    public Period(String sheetId, String name, LocalDate fromDate, LocalDate toDate) {
        this.sheetId = sheetId;
        this.name = name;
        this.fromDate = fromDate;
        this.toDate = toDate;
    }

    /** Whether this period shares any day with the inclusive range from..to. */
    public boolean overlaps(LocalDate from, LocalDate to) {
        return !fromDate.isAfter(to) && !from.isAfter(toDate);
    }

    /** Whether a date falls inside this period (both ends inclusive). */
    public boolean contains(LocalDate on) {
        return !on.isBefore(fromDate) && !on.isAfter(toDate);
    }

    /**
     * Close the period, fixing each person's due-total for it as it is now; its own due-total is
     * their sum.
     */
    public void close(Map<Long, BigDecimal> perPerson) {
        close(perPerson, false);
    }

    /**
     * Close the period, or soft-close it ({@code soft}): either way each person's due-total for it,
     * and so its own, is fixed as it is now.
     */
    public void close(Map<Long, BigDecimal> perPerson, boolean soft) {
        this.closed = true;
        this.soft = soft;
        this.personTotals.clear();
        this.personTotals.putAll(perPerson);
        this.closedTotal = perPerson.values().stream().reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    /** Close or soft-close the period as above, fixing each person's carried figure for it too. */
    public void close(Map<Long, BigDecimal> perPerson, Map<Long, BigDecimal> carried, boolean soft) {
        close(perPerson, soft);
        this.personCarried.clear();
        this.personCarried.putAll(carried);
    }

    /** Reopen the period: its due-total is live again. */
    public void reopen() {
        this.closed = false;
        this.soft = false;
        this.closedTotal = null;
        this.personTotals.clear();
        this.personCarried.clear();
        this.cutsFixed = false;
        this.poolCuts.clear();
    }

    /** Fix each pool member's cut for the period as it is now (a member with no cut left out). */
    public void fixCuts(Map<String, BigDecimal> cuts) {
        this.cutsFixed = true;
        this.poolCuts.clear();
        this.poolCuts.putAll(cuts);
    }

    /** Whether the pool members' cuts for the period are fixed (it was closed or soft-closed). */
    public boolean isCutsFixed() {
        return cutsFixed;
    }

    /** Each pool member's fixed cut for the period, by member key (empty while open). */
    public Map<String, BigDecimal> getPoolCuts() {
        return poolCuts;
    }

    /** Each person's fixed carried figure for the period, by person id (empty while open). */
    public Map<Long, BigDecimal> getPersonCarried() {
        return personCarried;
    }

    /** Each person's opening balance for the period, by person id (none: 0.00). */
    public Map<Long, BigDecimal> getPersonOpenings() {
        return personOpenings;
    }

    /** Add an amount to a person's opening balance for the period. */
    public void addOpening(Long personId, BigDecimal amount) {
        personOpenings.merge(personId, amount, BigDecimal::add);
    }

    /** Take an amount back off a person's opening balance for the period (back to none at 0.00). */
    public void takeOpening(Long personId, BigDecimal amount) {
        BigDecimal left = personOpenings.getOrDefault(personId, BigDecimal.ZERO).subtract(amount);
        if (left.signum() == 0) {
            personOpenings.remove(personId);
        } else {
            personOpenings.put(personId, left);
        }
    }

    /** Each person's fixed due-total for the period, by person id (empty while open). */
    public Map<Long, BigDecimal> getPersonTotals() {
        return personTotals;
    }

    /** Whether a steward has locked the period (it cannot then be reopened). */
    public boolean isLocked() {
        return locked;
    }

    public void setLocked(boolean locked) {
        this.locked = locked;
    }

    public boolean isClosed() {
        return closed;
    }

    /** Whether the period is soft-closed (its figures fixed, its claims still changeable). */
    public boolean isSoft() {
        return soft;
    }

    /** Whether the period is fully closed: no claim dated inside it may change. */
    public boolean isHardClosed() {
        return closed && !soft;
    }

    /** The most open (OPEN or PENDING) claims a person may have in the period; null: no cap. */
    public Integer getCap() {
        return cap;
    }

    public void setCap(Integer cap) {
        this.cap = cap;
    }

    public BigDecimal getClosedTotal() {
        return closedTotal;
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
}
