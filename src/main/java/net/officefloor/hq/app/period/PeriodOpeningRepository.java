package net.officefloor.hq.app.period;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PeriodOpeningRepository extends JpaRepository<PeriodOpening, PeriodOpening.Key> {

    /** The opening balances of the periods. */
    List<PeriodOpening> findByPeriodIdIn(Collection<Long> periodIds);

    /** The opening balances of a period. */
    List<PeriodOpening> findByPeriodId(Long periodId);
}
