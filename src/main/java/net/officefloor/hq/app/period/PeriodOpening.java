package net.officefloor.hq.app.period;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** A person's opening balance for a period: every pasted amount for them and the period, added up. */
@Entity
@Table(name = "period_opening")
public class PeriodOpening {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "amount", nullable = false)
    private BigDecimal amount = BigDecimal.ZERO.setScale(2);

    protected PeriodOpening() {
    }

    public PeriodOpening(String sheetId, Long periodId, Long personId) {
        this.sheetId = sheetId;
        this.periodId = periodId;
        this.personId = personId;
    }

    /** Add an amount to the balance. */
    public void add(BigDecimal more) {
        amount = amount.add(more).setScale(2);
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
