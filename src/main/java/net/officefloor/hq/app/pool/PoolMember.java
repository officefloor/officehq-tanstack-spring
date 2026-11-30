package net.officefloor.hq.app.pool;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A person's (or another pool's) place in a pool, with their share percent (more than 0.00, at most 100.00). */
@Entity
@Table(name = "pool_member")
public class PoolMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "pool_id", nullable = false)
    private Long poolId;

    @Column(name = "person_id")
    private Long personId;

    @Column(name = "member_pool_id")
    private Long memberPoolId;

    @Column(name = "share", nullable = false, precision = 5, scale = 2)
    private BigDecimal share;

    /** The first day of the membership (inclusive), or null for no start. */
    @Column(name = "from_date")
    private LocalDate fromDate;

    /** The last day of the membership (inclusive), or null for no end. */
    @Column(name = "to_date")
    private LocalDate toDate;

    protected PoolMember() {
    }

    public PoolMember(String sheetId, Long poolId, Long personId, BigDecimal share) {
        this.sheetId = sheetId;
        this.poolId = poolId;
        this.personId = personId;
        this.share = share;
    }

    /** A pool's place in another pool (this pool's pot is its cut there). */
    public static PoolMember ofPool(String sheetId, Long poolId, Long memberPoolId, BigDecimal share) {
        PoolMember m = new PoolMember(sheetId, poolId, null, share);
        m.memberPoolId = memberPoolId;
        return m;
    }

    /** The pool that is this member, or null when the member is a person. */
    public Long getMemberPoolId() {
        return memberPoolId;
    }

    public Long getPoolId() {
        return poolId;
    }

    public Long getPersonId() {
        return personId;
    }

    /** Hand the place in the pool to another person (one merged into them). */
    public void moveTo(Long personId) {
        this.personId = personId;
    }

    /** Add another share to this member's (the share of one merged into them). */
    public void addShare(BigDecimal more) {
        this.share = this.share.add(more);
    }

    public BigDecimal getShare() {
        return share;
    }

    /** Date the membership: from and to (inclusive), each optional. */
    public void setDates(LocalDate from, LocalDate to) {
        this.fromDate = from;
        this.toDate = to;
    }

    public LocalDate getFromDate() {
        return fromDate;
    }

    public LocalDate getToDate() {
        return toDate;
    }

    /** Whether the membership's dates include the day. */
    public boolean isMemberOn(LocalDate day) {
        return (fromDate == null || !day.isBefore(fromDate)) && (toDate == null || !day.isAfter(toDate));
    }
}
