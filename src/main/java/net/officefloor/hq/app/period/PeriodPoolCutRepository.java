package net.officefloor.hq.app.period;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PeriodPoolCutRepository extends JpaRepository<PeriodPoolCut, Long> {

    List<PeriodPoolCut> findByPeriodIdIn(Collection<Long> periodIds);

    @Modifying
    @Query("delete from PeriodPoolCut c where c.periodId = :periodId")
    void deleteByPeriodId(@Param("periodId") Long periodId);
}
