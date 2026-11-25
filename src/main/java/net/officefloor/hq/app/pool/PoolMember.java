package net.officefloor.hq.app.pool;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** A pool's member: a person (at most once per pool) or another pool (a member of at most one pool), with a share percent. */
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
