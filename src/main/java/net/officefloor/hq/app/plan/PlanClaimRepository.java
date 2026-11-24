package net.officefloor.hq.app.plan;

import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanClaimRepository extends JpaRepository<PlanClaim, Long> {

    long countByPlanId(long planId);

    boolean existsByPlanIdAndDate(long planId, LocalDate date);
}
