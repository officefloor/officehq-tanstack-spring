package net.officefloor.hq.app.plans;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanChangeRepository extends JpaRepository<PlanChange, Long> {

    /** The plans' amount changes, oldest first. */
    List<PlanChange> findByPlanIdInOrderByIdAsc(List<Long> planIds);

    List<PlanChange> findByPlanIdOrderByIdAsc(long planId);
}
