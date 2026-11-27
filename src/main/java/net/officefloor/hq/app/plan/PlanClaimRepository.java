package net.officefloor.hq.app.plan;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlanClaimRepository extends JpaRepository<PlanClaim, Long> {

    boolean existsByPlanIdAndPlanDate(Long planId, LocalDate planDate);

    List<PlanClaim> findByPlanId(Long planId);

    List<PlanClaim> findByPlanIdOrderByPlanDateAscIdAsc(Long planId);

    /** How many claims each of the sheet's plans has made: rows of [plan id, count]. */
    @Query("SELECT pc.planId, COUNT(pc) FROM PlanClaim pc WHERE pc.sheetId = :sheetId GROUP BY pc.planId")
    List<Object[]> countsBySheet(@Param("sheetId") String sheetId);
}
