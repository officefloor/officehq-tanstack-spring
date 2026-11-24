package net.officefloor.hq.app.period;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PeriodRepository extends JpaRepository<Period, Long> {

    /** The sheet's periods in date order. */
    List<Period> findBySheetIdOrderByFromDateAsc(String sheetId);

    boolean existsBySheetIdAndNameIgnoreCase(String sheetId, String name);

    /** Whether any of the sheet's periods shares a day with from..to (both inclusive). */
    @Query("select count(p) > 0 from Period p where p.sheetId = :sheetId"
            + " and p.fromDate <= :to and p.toDate >= :from")
    boolean overlaps(String sheetId, LocalDate from, LocalDate to);

    java.util.Optional<Period> findByIdAndSheetId(Long id, String sheetId);

    /** The sheet's period whose dates contain the date, if any. */
    @Query("select p from Period p where p.sheetId = :sheetId and p.fromDate <= :date and p.toDate >= :date")
    java.util.Optional<Period> periodOn(String sheetId, LocalDate date);

    /** Whether the date falls inside one of the sheet's closed periods. */
    @Query("select count(p) > 0 from Period p where p.sheetId = :sheetId and p.closed = true"
            + " and p.fromDate <= :date and p.toDate >= :date")
    boolean closedOn(String sheetId, LocalDate date);
}
