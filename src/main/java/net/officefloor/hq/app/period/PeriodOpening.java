package net.officefloor.hq.app.period;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Objects;

/** A person's opening balance for a period: the amounts pasted for it, added up. It is part of the
 *  person's carried figure for the period. */
@Entity
@Table(name = "period_person_opening")
@IdClass(PeriodOpening.Key.class)
public class PeriodOpening {

    /** A period opening's key: its period and person. */
    public static class Key implements Serializable {
        private Long periodId;
        private Long personId;

        public Key() {
        }

        public Key(Long periodId, Long personId) {
            this.periodId = periodId;
            this.personId = personId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(periodId, k.periodId) && Objects.equals(personId, k.personId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(periodId, personId);
        }
    }

    @Id
    @Column(name = "period_id")
    private Long periodId;

    @Id
    @Column(name = "person_id")
    private Long personId;

    @Column(nullable = false)
    private BigDecimal amount;

    protected PeriodOpening() {
    }

    public PeriodOpening(Long periodId, Long personId) {
        this.periodId = periodId;
        this.personId = personId;
        this.amount = BigDecimal.ZERO.setScale(2);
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

    /** Add an amount to the opening balance. */
    public void add(BigDecimal more) {
        amount = amount.add(more).setScale(2);
    }
}
