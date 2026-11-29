package net.officefloor.hq.app.pools;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A member of a pool — a person on the sheet, or another pool (a sub-pool) — with their share percent (more than 0.00, at most 100.00). */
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

    /** The person, or null when the member is a pool. */
    @Column(name = "person_id")
    private Long personId;

    /** The member pool, or null when the member is a person. */
    @Column(name = "member_pool_id")
    private Long memberPoolId;

    @Column(name = "share", nullable = false, precision = 5, scale = 2)
    private BigDecimal share;

    /** The first day the membership is in force (null: from the beginning of time). */
    @Column(name = "from_date")
    private LocalDate fromDate;

    /** The last day the membership is in force (null: open-ended). */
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

    public Long getId() { return id; }
    public String getSheetId() { return sheetId; }
    public Long getPoolId() { return poolId; }
    public Long getPersonId() { return personId; }
    public Long getMemberPoolId() { return memberPoolId; }
    public BigDecimal getShare() { return share; }
    public LocalDate getFromDate() { return fromDate; }
    public LocalDate getToDate() { return toDate; }
    /** Set the dates the membership is in force (either null: unbounded on that side). */
    public PoolMember during(LocalDate from, LocalDate to) {
        this.fromDate = from;
        this.toDate = to;
        return this;
    }
    /** Whether the membership is in force on the day: on or after its from-date, and on or before its to-date. */
    public boolean inForceOn(LocalDate day) {
        return (fromDate == null || !day.isBefore(fromDate)) && (toDate == null || !day.isAfter(toDate));
    }
    /** Move the membership to another person (it keeps its place in the pool). */
    public void setPersonId(Long personId) { this.personId = personId; }
    public void setShare(BigDecimal share) { this.share = share; }
}
