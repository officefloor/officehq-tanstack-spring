package net.officefloor.hq.app.period;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PeriodPersonTotalRepository extends JpaRepository<PeriodPersonTotal, Long> {

    List<PeriodPersonTotal> findByPeriodIdIn(Collection<Long> periodIds);

    void deleteByPeriodId(Long periodId);
}
