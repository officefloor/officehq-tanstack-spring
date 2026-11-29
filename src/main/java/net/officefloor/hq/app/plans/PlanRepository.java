package net.officefloor.hq.app.plans;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanRepository extends JpaRepository<Plan, Long> {

    /** The sheet's plans, in the order they were added. */
    List<Plan> findBySheetIdOrderByIdAsc(String sheetId);
}
