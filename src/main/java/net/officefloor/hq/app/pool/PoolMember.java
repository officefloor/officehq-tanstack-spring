package net.officefloor.hq.app.pool;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import net.officefloor.hq.app.person.Person;

/** A member of a pool: a person of the sheet (at most once per pool) with a share percent. */
@Entity
@Table(name = "pool_member")
public class PoolMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pool_id", nullable = false, updatable = false)
    private Pool pool;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "person_id", nullable = false, updatable = false)
    private Person person;

    @Column(name = "share", nullable = false, precision = 5, scale = 2)
    private BigDecimal share;

    protected PoolMember() {
    }

    public PoolMember(Pool pool, Person person, BigDecimal share) {
        this.pool = pool;
        this.person = person;
        this.share = share;
    }

    public Long getId() {
        return id;
    }

    public Pool getPool() {
        return pool;
    }

    public Person getPerson() {
        return person;
    }

    public BigDecimal getShare() {
        return share;
    }

    /** The share counted toward the pool's total: a retired member's (a retirement date set) counts as none. */
    public BigDecimal getCountedShare() {
        return person.isRetired() ? BigDecimal.ZERO.setScale(2) : share;
    }
}
