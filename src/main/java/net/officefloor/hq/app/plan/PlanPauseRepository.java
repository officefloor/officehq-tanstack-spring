package net.officefloor.hq.app.plan;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanPauseRepository extends JpaRepository<PlanPause, Long> {

    List<PlanPause> findByPlanIdOrderByIdAsc(long planId);

    /** The plan's pause still in force (not resumed), if any. */
    Optional<PlanPause> findFirstByPlanIdAndResumedOnIsNull(long planId);
}
