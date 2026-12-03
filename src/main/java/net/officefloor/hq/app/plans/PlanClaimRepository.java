package net.officefloor.hq.app.plans;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanClaimRepository extends JpaRepository<PlanClaim, Long> {

    List<PlanClaim> findBySheetId(String sheetId);

    boolean existsByPlanIdAndPlanOn(Long planId, LocalDate on);
}
