package net.officefloor.hq.app.plan;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanPauseRepository extends JpaRepository<PlanPause, Long> {

    List<PlanPause> findByPlanIdOrderByIdAsc(Long planId);

    List<PlanPause> findByPlanIdIn(Collection<Long> planIds);

    /** The plan's pause that has not been resumed yet, if it is paused. */
    Optional<PlanPause> findFirstByPlanIdAndResumedOnIsNull(Long planId);
}
