package net.officefloor.hq.app.period;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** A sheet's last rollover: what it generated and set, so it can be undone on the day it was made. */
@Entity
@Table(name = "last_rollover")
public class LastRollover {

    @Id
    @Column(name = "sheet_id")
    private String sheetId;

    @Column(name = "made_by")
    private String madeBy;

    /** The sheet's today when the rollover was made. */
    @Column(name = "made_on")
    private LocalDate madeOn;

    /** The fiscal year rolled over, by the calendar year it starts in. */
    @Column(name = "fiscal_year")
    private Integer fiscalYear;

    /** The fiscal years rolled over and not undone: their balances have been carried. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "last_rollover_year", joinColumns = @JoinColumn(name = "sheet_id"))
    @Column(name = "fiscal_year")
    private Set<Integer> rolledYears = new LinkedHashSet<>();

    /** The period the opening balances were added to; null when none were set. */
    @Column(name = "opening_period_id")
    private Long openingPeriodId;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "last_rollover_period", joinColumns = @JoinColumn(name = "sheet_id"))
    @Column(name = "period_id")
    private Set<Long> periodIds = new LinkedHashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "last_rollover_opening", joinColumns = @JoinColumn(name = "sheet_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "amount", precision = 14, scale = 2)
    private Map<Long, BigDecimal> openings = new LinkedHashMap<>();

    protected LastRollover() {
    }

    public LastRollover(String sheetId) {
        this.sheetId = sheetId;
    }

    /** Make this the record of a new rollover, forgetting the one before. */
    public void reset(String madeBy, LocalDate madeOn, int fiscalYear) {
        this.madeBy = madeBy;
        this.madeOn = madeOn;
        this.fiscalYear = fiscalYear;
        this.openingPeriodId = null;
        this.periodIds.clear();
        this.openings.clear();
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getMadeBy() {
        return madeBy;
    }

    public LocalDate getMadeOn() {
        return madeOn;
    }

    public Set<Integer> getRolledYears() {
        return rolledYears;
    }

    /** Whether there is a rollover to undo. */
    public boolean isUndoable() {
        return madeBy != null;
    }

    /** Forget the last rollover once it is undone: its year's balances may be carried again. */
    public void clear() {
        if (fiscalYear != null) {
            rolledYears.remove(fiscalYear);
        }
        this.madeBy = null;
        this.madeOn = null;
        this.fiscalYear = null;
        this.openingPeriodId = null;
        this.periodIds.clear();
        this.openings.clear();
    }

    public Integer getFiscalYear() {
        return fiscalYear;
    }

    public Long getOpeningPeriodId() {
        return openingPeriodId;
    }

    public void setOpeningPeriodId(Long openingPeriodId) {
        this.openingPeriodId = openingPeriodId;
    }

    public Set<Long> getPeriodIds() {
        return periodIds;
    }

    public Map<Long, BigDecimal> getOpenings() {
        return openings;
    }
}
