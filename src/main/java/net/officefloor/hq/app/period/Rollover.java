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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A year-end rollover made on a sheet: the fiscal year rolled over, the steward who made it and the
 * sheet's today when they did, the periods it generated and the opening balances it set, so the
 * last one can be undone.
 */
@Entity
@Table(name = "rollover")
public class Rollover {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "fy", nullable = false)
    private int fy;

    @Column(name = "made_by", nullable = false)
    private String madeBy;

    @Column(name = "made_on", nullable = false)
    private LocalDate madeOn;

    @Column(name = "undone", nullable = false)
    private boolean undone;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "rollover_period", joinColumns = @JoinColumn(name = "rollover_id"))
    @Column(name = "period_id", nullable = false)
    private Set<Long> periodIds = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "rollover_opening", joinColumns = @JoinColumn(name = "rollover_id"))
    private List<Opening> openings = new ArrayList<>();

    /** One opening balance the rollover added: to a person, for a period. */
    @Embeddable
    public static class Opening {
        @Column(name = "period_id", nullable = false)
        private Long periodId;
        @Column(name = "person_id", nullable = false)
        private Long personId;
        @Column(name = "amount", precision = 16, scale = 2, nullable = false)
        private BigDecimal amount;

        protected Opening() {}

        public Opening(Long periodId, Long personId, BigDecimal amount) {
            this.periodId = periodId;
            this.personId = personId;
            this.amount = amount;
        }

        public Long getPeriodId() { return periodId; }
        public Long getPersonId() { return personId; }
        public BigDecimal getAmount() { return amount; }
    }

    protected Rollover() {}

    public Rollover(String sheetId, int fy, String madeBy, LocalDate madeOn) {
        this.sheetId = sheetId;
        this.fy = fy;
        this.madeBy = madeBy;
        this.madeOn = madeOn;
    }

    public Long getId() { return id; }
    public String getSheetId() { return sheetId; }
    public int getFy() { return fy; }
    public String getMadeBy() { return madeBy; }
    public LocalDate getMadeOn() { return madeOn; }
    public boolean isUndone() { return undone; }
    public Set<Long> getPeriodIds() { return periodIds; }
    public List<Opening> getOpenings() { return openings; }

    public void addPeriod(Long periodId) { periodIds.add(periodId); }

    public void addOpening(Long periodId, Long personId, BigDecimal amount) {
        openings.add(new Opening(periodId, personId, amount));
    }

    public void undo() { this.undone = true; }
}
