package net.officefloor.hq.app.plan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A claim a plan made: the plan date it was made for (at most one per plan and date). */
@Entity
@Table(name = "plan_claim")
public class PlanClaim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_id", nullable = false)
    private long planId;

    @Column(name = "plan_date", nullable = false)
    private LocalDate date;

    @Column(name = "claim_id", nullable = false)
    private long claimId;

    protected PlanClaim() {}

    public PlanClaim(long planId, LocalDate date, long claimId) {
        this.planId = planId;
        this.date = date;
        this.claimId = claimId;
    }

    public Long getId() { return id; }

    public long getPlanId() { return planId; }

    public LocalDate getDate() { return date; }

    public long getClaimId() { return claimId; }
}
