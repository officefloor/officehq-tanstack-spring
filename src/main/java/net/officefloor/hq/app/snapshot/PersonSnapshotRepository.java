package net.officefloor.hq.app.snapshot;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonSnapshotRepository extends JpaRepository<PersonSnapshot, Long> {

    /** The sheet's snapshot lines, oldest first. */
    List<PersonSnapshot> findBySheetIdOrderByIdAsc(String sheetId);
}
