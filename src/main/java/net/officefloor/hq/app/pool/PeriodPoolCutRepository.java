package net.officefloor.hq.app.pool;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PeriodPoolCutRepository extends JpaRepository<PeriodPoolCut, Long> {

    List<PeriodPoolCut> findBySheetId(String sheetId);

    void deleteByPeriodId(Long periodId);
}
