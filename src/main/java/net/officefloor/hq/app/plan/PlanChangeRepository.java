package net.officefloor.hq.app.plan;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PlanChangeRepository extends JpaRepository<PlanChange, Long> {

    /** A plan's amount changes, oldest first. */
    List<PlanChange> findByPlanIdOrderByIdAsc(Long planId);

    /** The amount changes of all the sheet's plans, oldest first. */
    @Query("SELECT pc FROM PlanChange pc WHERE pc.planId IN (SELECT p.id FROM Plan p WHERE p.sheetId = :sheetId) "
            + "ORDER BY pc.id ASC")
    List<PlanChange> findBySheet(String sheetId);
}
