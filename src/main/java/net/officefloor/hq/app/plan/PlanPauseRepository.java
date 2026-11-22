package net.officefloor.hq.app.plan;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanPauseRepository extends JpaRepository<PlanPause, Long> {

    List<PlanPause> findByPlanIdIn(Collection<Long> planIds);

    List<PlanPause> findByPlanId(Long planId);

    /** The plan's pause not resumed yet, if it is paused. */
    Optional<PlanPause> findFirstByPlanIdAndResumedOnIsNull(Long planId);
}
