package net.officefloor.hq.app.period;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PeriodRepository extends JpaRepository<Period, Long> {

    /** The sheet's periods, earliest first. */
    List<Period> findBySheetIdOrderByFromAsc(String sheetId);

    Optional<Period> findByIdAndSheetId(Long id, String sheetId);

    /** Whether the date falls inside a closed period on the sheet. */
    default boolean closedOn(String sheetId, LocalDate date) {
        return findBySheetIdOrderByFromAsc(sheetId).stream().anyMatch(p -> p.isClosed() && p.contains(date));
    }

    /** Whether the date falls inside a soft-closed period on the sheet. */
    default boolean softClosedOn(String sheetId, LocalDate date) {
        return findBySheetIdOrderByFromAsc(sheetId).stream().anyMatch(p -> p.isSoftClosed() && p.contains(date));
    }

    List<Period> findBySheetIdAndNameIgnoreCase(String sheetId, String name);
}
