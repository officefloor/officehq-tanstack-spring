package net.officefloor.hq.app.plans;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** The claim a plan made for one of its dates. */
@Entity
@Table(name = "plan_claim")
public class PlanClaim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "plan_id", nullable = false)
    private Long planId;

    @Column(name = "claim_id", nullable = false)
    private Long claimId;

    @Column(name = "plan_on", nullable = false)
    private LocalDate planOn;

    protected PlanClaim() {
    }

    public PlanClaim(String sheetId, Long planId, Long claimId, LocalDate on) {
        this.sheetId = sheetId;
        this.planId = planId;
        this.claimId = claimId;
        this.planOn = on;
    }

    public Long getId() {
        return id;
    }

    public Long getPlanId() {
        return planId;
    }

    public Long getClaimId() {
        return claimId;
    }

    public LocalDate getPlanOn() {
        return planOn;
    }

    /** Moves the record with its plan to another sheet. */
    public void transferTo(String sheetId) {
        this.sheetId = sheetId;
    }
}
