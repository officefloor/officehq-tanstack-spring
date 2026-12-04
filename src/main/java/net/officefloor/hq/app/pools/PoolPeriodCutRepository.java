package net.officefloor.hq.app.pools;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PoolPeriodCutRepository extends JpaRepository<PoolPeriodCut, Long> {

    List<PoolPeriodCut> findBySheetId(String sheetId);

    @Modifying
    @Query("delete from PoolPeriodCut c where c.periodId = :periodId")
    void deleteByPeriod(Long periodId);
}
