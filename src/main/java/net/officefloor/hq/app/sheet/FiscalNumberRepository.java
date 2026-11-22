package net.officefloor.hq.app.sheet;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FiscalNumberRepository extends JpaRepository<FiscalNumber, Long> {

    Optional<FiscalNumber> findBySheetIdAndFiscalYear(String sheetId, String fiscalYear);
}
