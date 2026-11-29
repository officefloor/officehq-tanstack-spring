package net.officefloor.hq.app.plans;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanPauseRepository extends JpaRepository<PlanPause, Long> {

    List<PlanPause> findByPlanIdIn(List<Long> planIds);

    List<PlanPause> findByPlanId(long planId);

    Optional<PlanPause> findFirstByPlanIdAndResumedOnIsNull(long planId);
}
