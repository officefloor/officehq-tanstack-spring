package net.officefloor.hq.app.period;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RolloverRepository extends JpaRepository<Rollover, Long> {

    /** The sheet's last rollover made. */
    Optional<Rollover> findFirstBySheetIdOrderByIdDesc(String sheetId);

    /** Whether the sheet has a rollover of the fiscal year that is not undone. */
    boolean existsBySheetIdAndFiscalYearAndUndoneFalse(String sheetId, int fiscalYear);
}
