package net.officefloor.hq.app.plan;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PlanClaimRepository extends JpaRepository<PlanClaim, Long> {

    boolean existsByPlanIdAndDate(Long planId, LocalDate date);

    /** How many claims each of the sheet's plans has made: rows of plan id and count. */
    @Query("SELECT pc.planId, COUNT(pc) FROM PlanClaim pc WHERE pc.planId IN "
            + "(SELECT p.id FROM Plan p WHERE p.sheetId = :sheetId) GROUP BY pc.planId")
    List<Object[]> countsBySheet(String sheetId);
}
