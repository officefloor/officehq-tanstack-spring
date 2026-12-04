package net.officefloor.hq.app.period;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PeriodRepository extends JpaRepository<Period, Long> {

    /** The sheet's periods, by from-date. */
    List<Period> findBySheetIdOrderByFromAscIdAsc(String sheetId);

    boolean existsBySheetIdAndNameIgnoreCase(String sheetId, String name);
}
