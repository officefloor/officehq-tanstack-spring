package net.officefloor.hq.app.period;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PeriodOpeningRepository extends JpaRepository<PeriodOpening, Long> {

    List<PeriodOpening> findBySheetId(String sheetId);

    List<PeriodOpening> findByPeriodId(Long periodId);

    Optional<PeriodOpening> findByPeriodIdAndPersonId(Long periodId, Long personId);
}
