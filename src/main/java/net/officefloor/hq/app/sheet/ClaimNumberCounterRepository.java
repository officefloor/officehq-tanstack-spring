package net.officefloor.hq.app.sheet;

import java.util.Collection;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClaimNumberCounterRepository extends JpaRepository<ClaimNumberCounter, ClaimNumberCounter.Key> {

    Optional<ClaimNumberCounter> findBySheetIdAndFiscalYear(String sheetId, int fiscalYear);

    /** The greatest number any of the sheets gave out in the fiscal year (0: none). */
    @Query("select coalesce(max(c.lastNumber), 0) from ClaimNumberCounter c"
            + " where c.sheetId in :sheetIds and c.fiscalYear = :fiscalYear")
    long lastAmong(Collection<String> sheetIds, int fiscalYear);
}
