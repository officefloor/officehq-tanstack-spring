package net.officefloor.hq.app.periods;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** A sheet's last rollover: who made it, the sheet's today then, the old fiscal year, the periods it generated and the
 *  opening balances it set — what an undo takes back. */
@Entity
@Table(name = "rollover_record")
public class RolloverRecord {

    @Id
    @Column(name = "sheet_id")
    private String sheetId;

    @Column(name = "made_by", nullable = false)
    private String madeBy;

    @Column(name = "made_on", nullable = false)
    private LocalDate madeOn;

    @Column(name = "fy", nullable = false)
    private String fy;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "rollover_record_period", joinColumns = @JoinColumn(name = "sheet_id"))
    @Column(name = "period_id")
    private Set<Long> periodIds = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "rollover_record_opening", joinColumns = @JoinColumn(name = "sheet_id"))
    private List<Opening> openings = new ArrayList<>();

    /** An opening balance a rollover added: the period, the person and the amount. */
    @Embeddable
    public static class Opening {
        @Column(name = "period_id", nullable = false)
        private Long periodId;
        @Column(name = "person_id", nullable = false)
        private Long personId;
        @Column(name = "amount", nullable = false, precision = 14, scale = 2)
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

    protected RolloverRecord() {}

    public RolloverRecord(String sheetId, String madeBy, LocalDate madeOn, String fy) {
        this.sheetId = sheetId;
        this.madeBy = madeBy;
        this.madeOn = madeOn;
        this.fy = fy;
    }

    public String getSheetId() { return sheetId; }
    public String getMadeBy() { return madeBy; }
    public LocalDate getMadeOn() { return madeOn; }
    public String getFy() { return fy; }
    public Set<Long> getPeriodIds() { return periodIds; }
    public List<Opening> getOpenings() { return openings; }
}
