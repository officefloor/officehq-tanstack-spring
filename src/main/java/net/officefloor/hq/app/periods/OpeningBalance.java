package net.officefloor.hq.app.periods;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** An amount added to a person's carried figure for a period by a pasted opening balance line. */
@Entity
@Table(name = "opening_balance")
public class OpeningBalance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "amount", nullable = false, precision = 17, scale = 2)
    private BigDecimal amount;

    /** The rollover that made it, or null when it was made otherwise. */
    @Column(name = "rollover_id")
    private Long rolloverId;

    public Long getRolloverId() {
        return rolloverId;
    }

    public void setRolloverId(Long rolloverId) {
        this.rolloverId = rolloverId;
    }

    protected OpeningBalance() {
    }

    public OpeningBalance(String sheetId, Long periodId, Long personId, BigDecimal amount) {
        this.sheetId = sheetId;
        this.periodId = periodId;
        this.personId = personId;
        this.amount = amount;
    }

    public Long getId() {
        return id;
    }

    public Long getPeriodId() {
        return periodId;
    }

    public Long getPersonId() {
        return personId;
    }

    public void setPersonId(Long personId) {
        this.personId = personId;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
