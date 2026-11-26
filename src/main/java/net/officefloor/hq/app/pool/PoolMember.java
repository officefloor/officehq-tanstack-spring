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
import java.time.LocalDate;
import net.officefloor.hq.app.person.Person;

/**
 * A member of a pool with a share percent: either a person of the sheet (at most once per pool) or another
 * pool of the sheet (a member of at most one pool).
 */
@Entity
@Table(name = "pool_member")
public class PoolMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pool_id", nullable = false, updatable = false)
    private Pool pool;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", updatable = false)
    private Person person;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "member_pool_id", updatable = false)
    private Pool memberPool;

    @Column(name = "share", nullable = false, precision = 5, scale = 2)
    private BigDecimal share;

    @Column(name = "from_date", updatable = false)
    private LocalDate from;

    @Column(name = "to_date", updatable = false)
    private LocalDate to;

    protected PoolMember() {
    }

    public PoolMember(Pool pool, Person person, BigDecimal share) {
        this.pool = pool;
        this.person = person;
        this.share = share;
    }

    public PoolMember(Pool pool, Pool memberPool, BigDecimal share) {
        this.pool = pool;
        this.memberPool = memberPool;
        this.share = share;
    }

    /** A member of a crew's pool, never stored: its id (negative) given. */
    public static PoolMember ofCrew(long id, Pool pool, Person person, BigDecimal share) {
        PoolMember m = new PoolMember(pool, person, share);
        m.id = id;
        return m;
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

    /** The pool that is this member, or null when the member is a person. */
    public Pool getMemberPool() {
        return memberPool;
    }

    /** The member's name: the person's, or the member pool's. */
    public String getName() {
        return person != null ? person.getName() : memberPool.getName();
    }

    /** Whether the member is a retired person (a pool never is). */
    public boolean isRetired() {
        return person != null && person.isRetired();
    }

    /** Set the dates the membership runs over (inclusive; null: open-ended). */
    public PoolMember during(LocalDate from, LocalDate to) {
        this.from = from;
        this.to = to;
        return this;
    }

    /** The first day of the membership, or null when open-ended. */
    public LocalDate getFrom() {
        return from;
    }

    /** The last day of the membership, or null when open-ended. */
    public LocalDate getTo() {
        return to;
    }

    /** Whether the membership's dates include {@code day}: an inactive member is left out of its pool. */
    public boolean activeOn(LocalDate day) {
        if (day == null) {
            return true;
        }
        return (from == null || !day.isBefore(from)) && (to == null || !day.isAfter(to));
    }

    public BigDecimal getShare() {
        return share;
    }

    /**
     * The share counted toward the pool's total: as given, a retired person's included (a retired member is left
     * out of the cuts instead, their share spread over the others).
     */
    public BigDecimal getCountedShare() {
        return share;
    }
}
