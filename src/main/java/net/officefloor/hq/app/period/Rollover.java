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

/**
 * The last rollover made on a sheet: what it did, so that whoever made it may undo it on the same
 * sheet-today. A sheet holds at most one; a later rollover replaces it and an undo marks it undone.
 */
@Entity
@Table(name = "period_rollover")
public class Rollover {

    @Id
    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    /** The fiscal year rolled over (FY&lt;fy&gt;). */
    @Column(name = "fy", nullable = false)
    private int fy;

    @Column(name = "made_by", nullable = false)
    private String madeBy;

    /** The sheet's today when the rollover was made. */
    @Column(name = "made_on", nullable = false)
    private LocalDate madeOn;

    /** The period the opening balances were added to (null: none). */
    @Column(name = "opening_period_id")
    private Long openingPeriodId;

    /** Whether the last rollover has been undone (nothing left to undo). */
    @Column(name = "undone", nullable = false)
    private boolean undone;

    /** The fiscal years rolled over on the sheet and not undone. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_rollover_year", joinColumns = @JoinColumn(name = "sheet_id"))
    @Column(name = "fy", nullable = false)
    private Set<Integer> rolledYears = new LinkedHashSet<>();

    /** The ids of the periods the rollover generated. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_rollover_period", joinColumns = @JoinColumn(name = "sheet_id"))
    @Column(name = "period_id", nullable = false)
    private Set<Long> periodIds = new LinkedHashSet<>();

    /** The amount the rollover added to each person's opening balance, by person id. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "period_rollover_opening", joinColumns = @JoinColumn(name = "sheet_id"))
    @MapKeyColumn(name = "person_id")
    @Column(name = "amount", nullable = false)
    private Map<Long, BigDecimal> openings = new LinkedHashMap<>();

    protected Rollover() {
    }

    public Rollover(String sheetId) {
        this.sheetId = sheetId;
    }

    /** Make this the record of a new rollover, forgetting the one before. */
    public void reset(int fy, String madeBy, LocalDate madeOn) {
        this.fy = fy;
        this.madeBy = madeBy;
        this.madeOn = madeOn;
        this.openingPeriodId = null;
        this.undone = false;
        this.periodIds.clear();
        this.openings.clear();
    }

    /** Mark the last rollover undone: its year is no longer rolled over and nothing is left to undo. */
    public void markUndone() {
        this.undone = true;
        this.rolledYears.remove(fy);
        this.openingPeriodId = null;
        this.periodIds.clear();
        this.openings.clear();
    }

    public boolean isUndone() {
        return undone;
    }

    public Set<Integer> getRolledYears() {
        return rolledYears;
    }

    public String getSheetId() {
        return sheetId;
    }

    public int getFy() {
        return fy;
    }

    public String getMadeBy() {
        return madeBy;
    }

    public LocalDate getMadeOn() {
        return madeOn;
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
