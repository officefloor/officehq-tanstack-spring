package net.officefloor.hq.app.rollup;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SnapshotLineRepository extends JpaRepository<SnapshotLine, Long> {

    /** The sheet's snapshot lines, oldest first. */
    List<SnapshotLine> findBySheetIdOrderByIdAsc(String sheetId);

    /** A person's snapshot lines, oldest first. */
    List<SnapshotLine> findByPersonIdOrderByIdAsc(Long personId);
}
