package net.officefloor.hq.app.plan;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanClaimRepository extends JpaRepository<PlanClaim, Long> {

    List<PlanClaim> findByPlanIdIn(Collection<Long> planIds);

    boolean existsByPlanIdAndDate(Long planId, LocalDate date);
}
