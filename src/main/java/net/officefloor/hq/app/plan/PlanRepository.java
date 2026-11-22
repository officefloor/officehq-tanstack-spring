package net.officefloor.hq.app.plan;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface PlanRepository extends JpaRepository<Plan, Long> {

    /** The sheet's plans, in the order they were added. */
    List<Plan> findBySheetIdOrderByIdAsc(String sheetId);

    /** The sheet's plan, locked for update until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Plan p where p.id = :id and p.sheetId = :sheetId")
    Optional<Plan> findForUpdate(Long id, String sheetId);
}
