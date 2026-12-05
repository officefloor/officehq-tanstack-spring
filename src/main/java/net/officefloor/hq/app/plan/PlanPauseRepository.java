package net.officefloor.hq.app.plan;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PlanPauseRepository extends JpaRepository<PlanPause, Long> {

    List<PlanPause> findByPlanId(Long planId);

    Optional<PlanPause> findFirstByPlanIdAndResumedOnIsNull(Long planId);

    /** The pauses of all the sheet's plans. */
    @Query("SELECT pp FROM PlanPause pp WHERE pp.planId IN (SELECT p.id FROM Plan p WHERE p.sheetId = :sheetId)")
    List<PlanPause> findBySheet(String sheetId);
}
