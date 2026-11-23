package net.officefloor.hq.app.plan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import net.officefloor.hq.app.history.HistoryListener;

/** The claim a plan made for one of its dates. */
@Entity
@EntityListeners(HistoryListener.class)
@Table(name = "plan_claim")
public class PlanClaim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "plan_id", nullable = false)
    private Long planId;

    @Column(name = "plan_date", nullable = false)
    private LocalDate planDate;

    @Column(name = "claim_id", nullable = false)
    private Long claimId;

    protected PlanClaim() {
    }

    public PlanClaim(String sheetId, Long planId, LocalDate planDate, Long claimId) {
        this.sheetId = sheetId;
        this.planId = planId;
        this.planDate = planDate;
        this.claimId = claimId;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Long getPlanId() {
        return planId;
    }

    public LocalDate getPlanDate() {
        return planDate;
    }

    public Long getClaimId() {
        return claimId;
    }
}
