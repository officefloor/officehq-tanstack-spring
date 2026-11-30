package net.officefloor.hq.app.sheet;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimSequenceRepository extends JpaRepository<ClaimSequence, Long> {

    /** The sheet's sequence for the period (null: for claims in no period). */
    Optional<ClaimSequence> findBySheetIdAndPeriodId(String sheetId, Long periodId);
}
