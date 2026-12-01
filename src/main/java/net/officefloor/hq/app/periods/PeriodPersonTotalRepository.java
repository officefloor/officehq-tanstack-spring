package net.officefloor.hq.app.periods;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PeriodPersonTotalRepository extends JpaRepository<PeriodPersonTotal, Long> {

    List<PeriodPersonTotal> findByPeriodIdIn(Collection<Long> periodIds);

    @Modifying
    @Query("delete from PeriodPersonTotal t where t.periodId = :periodId")
    void deleteByPeriod(Long periodId);
}
