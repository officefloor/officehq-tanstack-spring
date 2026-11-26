package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimLogRepository extends JpaRepository<ClaimLog, Long> {

    /** Every log entry on the sheet, oldest first. */
    List<ClaimLog> findBySheetIdOrderByIdAsc(String sheetId);

    /** One claim's log, oldest first. */
    List<ClaimLog> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);
}
