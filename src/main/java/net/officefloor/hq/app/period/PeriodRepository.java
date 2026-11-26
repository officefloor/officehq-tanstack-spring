package net.officefloor.hq.app.period;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PeriodRepository extends JpaRepository<Period, Long> {

    /** The sheet's periods, by from-date. */
    List<Period> findBySheetIdOrderByFromDateAsc(String sheetId);

    /** The sheet's closed periods. */
    List<Period> findBySheetIdAndClosedTrue(String sheetId);

    List<Period> findBySheetIdAndNameIgnoreCase(String sheetId, String name);
}
