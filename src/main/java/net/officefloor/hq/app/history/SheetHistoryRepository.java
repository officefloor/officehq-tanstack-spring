package net.officefloor.hq.app.history;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SheetHistoryRepository extends JpaRepository<SheetHistory, Long> {

    /** The last state taken at the end of a today on or before {@code date}. */
    Optional<SheetHistory> findFirstBySheetIdAndTodayLessThanEqualOrderByIdDesc(String sheetId, LocalDate date);
}
