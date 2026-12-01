package net.officefloor.hq.app.sheet;

import java.util.Collection;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimSequenceRepository extends JpaRepository<ClaimSequence, Long> {

    /** The sheet's sequence for the period (null: for claims in no period). */
    default Optional<ClaimSequence> findBySheetIdAndPeriodId(String sheetId, Long periodId) {
        return findBySheetIdAndPeriodIdAndFiscalYearIsNull(sheetId, periodId);
    }

    Optional<ClaimSequence> findBySheetIdAndPeriodIdAndFiscalYearIsNull(String sheetId, Long periodId);

    /** The sheet's sheet-wide sequence of the fiscal year. */
    Optional<ClaimSequence> findBySheetIdAndPeriodIdIsNullAndFiscalYear(String sheetId, Integer fiscalYear);

    /** The sheet's sequences of the periods. */
    java.util.List<ClaimSequence> findBySheetIdAndPeriodIdIn(String sheetId, Collection<Long> periodIds);
}
