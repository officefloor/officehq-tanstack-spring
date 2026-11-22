package net.officefloor.hq.app.plan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A plan date a plan has made its claim for. */
@Entity
@Table(name = "plan_made")
public class PlanMade {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_id", nullable = false)
    private Long planId;

    @Column(name = "on_date", nullable = false)
    private LocalDate on;

    @Column(name = "claim_id", nullable = false)
    private Long claimId;

    protected PlanMade() {
    }

    public PlanMade(Long planId, LocalDate on, Long claimId) {
        this.planId = planId;
        this.on = on;
        this.claimId = claimId;
    }

    public Long getPlanId() {
        return planId;
    }

    public LocalDate getOn() {
        return on;
    }

    public Long getClaimId() {
        return claimId;
    }
}
