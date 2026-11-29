package net.officefloor.hq.app.plans;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanClaimRepository extends JpaRepository<PlanClaim, Long> {

    List<PlanClaim> findByPlanIdIn(List<Long> planIds);

    boolean existsByPlanIdAndOnDate(long planId, LocalDate onDate);
}
