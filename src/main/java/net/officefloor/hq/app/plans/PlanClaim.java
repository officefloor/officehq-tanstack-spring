package net.officefloor.hq.app.plans;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A claim a plan made for one of its dates; a plan makes at most one claim per date. */
@Entity
@Table(name = "plan_claim")
public class PlanClaim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_id", nullable = false)
    private long planId;

    @Column(name = "on_date", nullable = false)
    private LocalDate onDate;

    @Column(name = "claim_id", nullable = false)
    private long claimId;

    protected PlanClaim() {}

    public PlanClaim(long planId, LocalDate onDate, long claimId) {
        this.planId = planId;
        this.onDate = onDate;
        this.claimId = claimId;
    }

    public Long getId() { return id; }
    public long getPlanId() { return planId; }
    public LocalDate getOnDate() { return onDate; }
    public long getClaimId() { return claimId; }
}
