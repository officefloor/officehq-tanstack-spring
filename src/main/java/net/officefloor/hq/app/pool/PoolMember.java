package net.officefloor.hq.app.pool;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A person, or another pool, in a pool (exactly one of the two is set), with their share percent (two decimals, more than 0.00, at most 100.00). */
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

    /** The pool that is this member, when the member is a pool rather than a person. */
    @Column(name = "member_pool_id")
    private Long memberPoolId;

    @Column(name = "share", nullable = false, precision = 5, scale = 2)
    private BigDecimal share;

    /** The first day the membership holds (null: from the start). */
    @Column(name = "from_date")
    private LocalDate fromDate;

    /** The last day the membership holds (null: no end). */
    @Column(name = "to_date")
    private LocalDate toDate;

    protected PoolMember() {}

    public PoolMember(String sheetId, Long poolId, Long personId, BigDecimal share) {
        this.sheetId = sheetId;
        this.poolId = poolId;
        this.personId = personId;
        this.share = share;
    }

    /** A pool as a member of another pool. */
    public static PoolMember ofPool(String sheetId, Long poolId, Long memberPoolId, BigDecimal share) {
        PoolMember m = new PoolMember(sheetId, poolId, null, share);
        m.memberPoolId = memberPoolId;
        return m;
    }

    /** A crew's person as a member of the crew's pool (not stored): its id is the person's id negated. */
    public static PoolMember ofCrew(String sheetId, Long poolId, Long personId, BigDecimal share) {
        PoolMember m = new PoolMember(sheetId, poolId, personId, share);
        m.id = -personId;
        return m;
    }

    public Long getId() { return id; }

    public Long getMemberPoolId() { return memberPoolId; }

    public String getSheetId() { return sheetId; }

    public Long getPoolId() { return poolId; }

    public Long getPersonId() { return personId; }

    public BigDecimal getShare() { return share; }

    public LocalDate getFromDate() { return fromDate; }

    public LocalDate getToDate() { return toDate; }

    public void setDates(LocalDate fromDate, LocalDate toDate) {
        this.fromDate = fromDate;
        this.toDate = toDate;
    }

    /** Whether the membership's dates include the day. */
    public boolean isActiveOn(LocalDate day) {
        return (fromDate == null || !day.isBefore(fromDate)) && (toDate == null || !day.isAfter(toDate));
    }

    public void setPersonId(Long personId) { this.personId = personId; }

    public void setShare(BigDecimal share) { this.share = share; }
}
