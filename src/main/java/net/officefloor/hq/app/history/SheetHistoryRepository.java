package net.officefloor.hq.app.history;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SheetHistoryRepository extends JpaRepository<SheetHistory, Long> {

    /** A sheet's recorded states, the latest first. */
    List<SheetHistory> findBySheetIdOrderByIdDesc(String sheetId);
}
