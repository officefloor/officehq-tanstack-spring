package net.officefloor.hq.app.person;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SnapshotLineRepository extends JpaRepository<SnapshotLine, Long> {

    /** Every snapshot line of the sheet, oldest first. */
    List<SnapshotLine> findBySheetIdOrderByIdAsc(String sheetId);
}
