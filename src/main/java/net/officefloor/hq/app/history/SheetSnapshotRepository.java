package net.officefloor.hq.app.history;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SheetSnapshotRepository extends JpaRepository<SheetSnapshot, Long> {

    /** The snapshot last taken at the end of a day on or before the date, if any. */
    Optional<SheetSnapshot> findFirstBySheetIdAndLastDayLessThanEqualOrderByIdDesc(String sheetId,
            LocalDate day);
}
