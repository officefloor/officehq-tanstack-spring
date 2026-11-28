package net.officefloor.hq.app.plan;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanPauseRepository extends JpaRepository<PlanPause, Long> {

    List<PlanPause> findBySheetId(String sheetId);

    List<PlanPause> findByPlanId(Long planId);

    Optional<PlanPause> findFirstByPlanIdAndResumedOnIsNull(Long planId);
}
