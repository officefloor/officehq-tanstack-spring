package net.officefloor.hq.app.periods;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PeriodRepository extends JpaRepository<Period, Long> {

    /** The sheet's periods, by from-date. */
    List<Period> findBySheetIdOrderByFromAsc(String sheetId);

    boolean existsBySheetIdAndName(String sheetId, String name);
}
