package net.officefloor.hq.app.period;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** A year-end rollover made on a sheet: who made it, on which sheet-today, the fiscal year it rolled
 *  over, the periods it generated and the opening balances it added, and whether it has been undone. */
@Entity
@Table(name = "rollover")
public class Rollover {

    /** An opening balance a rollover added: to a person's opening for a period. */
    @Embeddable
    public static class Opening {
        @Column(name = "period_id", nullable = false)
        private Long periodId;

        @Column(name = "person_id", nullable = false)
        private Long personId;

        @Column(nullable = false)
        private BigDecimal amount;

        protected Opening() {
        }

        public Opening(Long periodId, Long personId, BigDecimal amount) {
            this.periodId = periodId;
            this.personId = personId;
            this.amount = amount;
        }

        public Long getPeriodId() {
            return periodId;
        }

        public Long getPersonId() {
            return personId;
        }

        public BigDecimal getAmount() {
            return amount;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "made_by", nullable = false)
    private String madeBy;

    @Column(name = "made_on", nullable = false)
    private LocalDate madeOn;

    @Column(name = "fiscal_year", nullable = false)
    private int fiscalYear;

    @Column(nullable = false)
    private boolean undone;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "rollover_period", joinColumns = @JoinColumn(name = "rollover_id"))
    @Column(name = "period_id")
    private List<Long> periodIds = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "rollover_opening", joinColumns = @JoinColumn(name = "rollover_id"))
    private List<Opening> openings = new ArrayList<>();

    protected Rollover() {
    }

    public Rollover(String sheetId, String madeBy, LocalDate madeOn, int fiscalYear, List<Long> periodIds,
            List<Opening> openings) {
        this.sheetId = sheetId;
        this.madeBy = madeBy;
        this.madeOn = madeOn;
        this.fiscalYear = fiscalYear;
        this.periodIds = new ArrayList<>(periodIds);
        this.openings = new ArrayList<>(openings);
    }

    public Long getId() {
        return id;
    }

    public String getMadeBy() {
        return madeBy;
    }

    public LocalDate getMadeOn() {
        return madeOn;
    }

    public int getFiscalYear() {
        return fiscalYear;
    }

    public boolean isUndone() {
        return undone;
    }

    public List<Long> getPeriodIds() {
        return periodIds;
    }

    public List<Opening> getOpenings() {
        return openings;
    }

    /** Mark the rollover undone. */
    public void undo() {
        undone = true;
    }
}
