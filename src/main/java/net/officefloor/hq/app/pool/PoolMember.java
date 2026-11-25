package net.officefloor.hq.app.pool;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A pool's member: a person (at most once per pool) or another pool (a member of at most one pool), with a share percent and optional from- and to-dates. */
@Entity
@Table(name = "pool_member")
public class PoolMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "person_id")
    private Long personId;

    @Column(name = "member_pool_id")
    private Long memberPoolId;

    @Column(name = "share", nullable = false, precision = 5, scale = 2)
    private BigDecimal share;

    /** The first day of the membership; null: from the beginning of time. */
    @Column(name = "from_date")
    private LocalDate from;

    /** The last day of the membership; null: open-ended. */
    @Column(name = "to_date")
    private LocalDate to;

    protected PoolMember() {}

    public PoolMember(Long personId, BigDecimal share) {
        this.personId = personId;
        this.share = share;
    }

    /** A member that is another pool, with the share. */
    public static PoolMember ofPool(Long memberPoolId, BigDecimal share) {
        PoolMember m = new PoolMember(null, share);
        m.memberPoolId = memberPoolId;
        return m;
    }

    /** Sets the membership's dates (either may be null: unbounded). */
    public PoolMember during(LocalDate from, LocalDate to) {
        this.from = from;
        this.to = to;
        return this;
    }

    public LocalDate getFrom() { return from; }

    public LocalDate getTo() { return to; }

    /** Whether the membership's dates include {@code day}. */
    public boolean inForceOn(LocalDate day) {
        return (from == null || !day.isBefore(from)) && (to == null || !day.isAfter(to));
    }

    public Long getId() { return id; }

    /** The member pool's id; null when the member is a person. */
    public Long getMemberPoolId() { return memberPoolId; }

    public Long getPersonId() { return personId; }

    public BigDecimal getShare() { return share; }

    /** Hands the membership to another person, keeping its place and share. */
    public void moveTo(Long personId) { this.personId = personId; }

    /** Adds {@code more} to the share. */
    public void addShare(BigDecimal more) { this.share = this.share.add(more); }
}
