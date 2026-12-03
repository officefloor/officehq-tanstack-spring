package net.officefloor.hq.app.asof;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SheetSnapshotRepository extends JpaRepository<SheetSnapshot, Long> {

    /** The sheet's latest recorded state. */
    Optional<SheetSnapshot> findFirstBySheetIdOrderByIdDesc(String sheetId);

    /** The sheet's latest state recorded while its today was on or before {@code day}. */
    Optional<SheetSnapshot> findFirstBySheetIdAndTodayLessThanEqualOrderByIdDesc(String sheetId, LocalDate day);

    /** Whether any state was recorded while the sheet's today was on or before {@code day}. */
    boolean existsBySheetIdAndTodayLessThanEqual(String sheetId, LocalDate day);
}
