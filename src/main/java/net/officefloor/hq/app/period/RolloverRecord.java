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

/**
 * A sheet's last rollover (one per sheet, replaced by the next), kept so the steward who made it can undo it
 * on the same sheet-today: the periods it generated and the opening balances it added.
 */
@Entity
@Table(name = "rollover_record")
public class RolloverRecord {

    /** An amount a rollover added to a person's opening balance for a period. */
    @Embeddable
    public static class OpeningSet {

        @Column(name = "period_id", nullable = false)
        private Long periodId;

        @Column(name = "person_id", nullable = false)
        private Long personId;

        @Column(name = "amount", nullable = false)
        private BigDecimal amount;

        protected OpeningSet() {
        }

        public OpeningSet(Long periodId, Long personId, BigDecimal amount) {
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

    @Column(name = "made_on")
    private LocalDate madeOn;

    @Column(name = "fy", nullable = false)
    private String fy;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "rollover_record_period", joinColumns = @JoinColumn(name = "record_id"))
    @Column(name = "period_id")
    private List<Long> periodIds = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "rollover_record_opening", joinColumns = @JoinColumn(name = "record_id"))
    private List<OpeningSet> openings = new ArrayList<>();

    protected RolloverRecord() {
    }

    public RolloverRecord(String sheetId, String madeBy, LocalDate madeOn, String fy) {
        this.sheetId = sheetId;
        this.madeBy = madeBy;
        this.madeOn = madeOn;
        this.fy = fy;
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

    public String getFy() {
        return fy;
    }

    public List<Long> getPeriodIds() {
        return periodIds;
    }

    public List<OpeningSet> getOpenings() {
        return openings;
    }
}
