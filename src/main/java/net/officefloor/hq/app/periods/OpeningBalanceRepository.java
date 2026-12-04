package net.officefloor.hq.app.periods;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OpeningBalanceRepository extends JpaRepository<OpeningBalance, Long> {

    List<OpeningBalance> findBySheetId(String sheetId);

    List<OpeningBalance> findByPersonId(Long personId);

    List<OpeningBalance> findByPeriodId(Long periodId);

    List<OpeningBalance> findByRolloverId(Long rolloverId);
}
