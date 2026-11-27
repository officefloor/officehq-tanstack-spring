package net.officefloor.hq.app.period;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PeriodRepository extends JpaRepository<Period, Long> {

    /** The periods of a sheet, earliest first. */
    List<Period> findBySheetIdOrderByFromDateAsc(String sheetId);

    Optional<Period> findBySheetIdAndName(String sheetId, String name);

    /** Whether a closed period of the sheet contains the date. */
    @Query("select count(p) > 0 from Period p where p.sheetId = :sheetId and p.closed = true and p.soft = false"
            + " and p.fromDate <= :on and p.toDate >= :on")
    boolean closedOn(@Param("sheetId") String sheetId, @Param("on") LocalDate on);

    /** Whether a soft-closed period of the sheet contains the date. */
    @Query("select count(p) > 0 from Period p where p.sheetId = :sheetId and p.closed = true and p.soft = true"
            + " and p.fromDate <= :on and p.toDate >= :on")
    boolean softClosedOn(@Param("sheetId") String sheetId, @Param("on") LocalDate on);

    boolean existsBySheetIdAndNameIgnoreCase(String sheetId, String name);
}
