package net.officefloor.hq.app.opening;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OpeningBalanceRepository extends JpaRepository<OpeningBalance, Long> {

    List<OpeningBalance> findBySheetId(String sheetId);

    List<OpeningBalance> findBySheetIdAndPersonId(String sheetId, Long personId);
}
