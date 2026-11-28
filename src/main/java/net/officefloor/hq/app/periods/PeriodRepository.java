package net.officefloor.hq.app.periods;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PeriodRepository extends JpaRepository<Period, Long> {

    /** The sheet's periods, by from-date. */
    List<Period> findBySheetIdOrderByFromAsc(String sheetId);

    boolean existsBySheetIdAndName(String sheetId, String name);

    Optional<Period> findByIdAndSheetId(Long id, String sheetId);

    /** Whether {@code date} falls inside a closed period of the sheet. */
    @Query("select count(p) > 0 from Period p where p.sheetId = :sheetId and p.closed = true"
            + " and p.from <= :date and p.to >= :date")
    boolean closedOn(@Param("sheetId") String sheetId, @Param("date") LocalDate date);

    /** Whether {@code date} falls inside a soft-closed period of the sheet. */
    @Query("select count(p) > 0 from Period p where p.sheetId = :sheetId and p.softClosed = true"
            + " and p.from <= :date and p.to >= :date")
    boolean softClosedOn(@Param("sheetId") String sheetId, @Param("date") LocalDate date);
}
