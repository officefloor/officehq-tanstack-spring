package net.officefloor.hq.app.plan;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanMadeRepository extends JpaRepository<PlanMade, Long> {

    List<PlanMade> findByPlanIdIn(Collection<Long> planIds);

    boolean existsByPlanIdAndOn(Long planId, LocalDate on);
}
