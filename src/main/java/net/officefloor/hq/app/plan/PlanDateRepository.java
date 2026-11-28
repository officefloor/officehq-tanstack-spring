package net.officefloor.hq.app.plan;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanDateRepository extends JpaRepository<PlanDate, Long> {

    List<PlanDate> findBySheetId(String sheetId);

    List<PlanDate> findByPlanIdOrderByOnDateAsc(Long planId);

    boolean existsByPlanIdAndOnDate(Long planId, LocalDate onDate);
}
