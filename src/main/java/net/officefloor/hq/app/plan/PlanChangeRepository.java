package net.officefloor.hq.app.plan;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanChangeRepository extends JpaRepository<PlanChange, Long> {

    /** The sheet's plan changes, oldest first. */
    List<PlanChange> findBySheetIdOrderByIdAsc(String sheetId);

    /** The plan's changes, oldest first. */
    List<PlanChange> findByPlanIdOrderByIdAsc(Long planId);

    List<PlanChange> findByPlanIdIn(List<Long> planIds);
}
