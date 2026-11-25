package net.officefloor.hq.app.period;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PeriodRepository extends JpaRepository<Period, Long> {

    /** The sheet's periods, earliest first. */
    List<Period> findBySheetIdOrderByFromAsc(String sheetId);

    List<Period> findBySheetIdAndNameIgnoreCase(String sheetId, String name);
}
