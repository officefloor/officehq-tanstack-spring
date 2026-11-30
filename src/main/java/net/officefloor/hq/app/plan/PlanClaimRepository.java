package net.officefloor.hq.app.plan;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanClaimRepository extends JpaRepository<PlanClaim, Long> {

    List<PlanClaim> findBySheetId(String sheetId);

    List<PlanClaim> findByPlanIdIn(List<Long> planIds);
}
