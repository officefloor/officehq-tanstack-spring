package net.officefloor.hq.app.plan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** The claim a plan made for one of its dates; a date that has one is never generated again. */
@Entity
@Table(name = "plan_claim")
public class PlanClaim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "plan_id", nullable = false, updatable = false)
    private Long planId;

    @Column(name = "plan_date", nullable = false, updatable = false)
    private LocalDate planDate;

    @Column(name = "claim_id", nullable = false, updatable = false)
    private Long claimId;

    protected PlanClaim() {
    }

    public PlanClaim(String sheetId, Long planId, LocalDate planDate, Long claimId) {
        this.sheetId = sheetId;
        this.planId = planId;
        this.planDate = planDate;
        this.claimId = claimId;
    }

    public Long getPlanId() {
        return planId;
    }

    public Long getClaimId() {
        return claimId;
    }

    public LocalDate getPlanDate() {
        return planDate;
    }
}
