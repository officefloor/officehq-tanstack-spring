package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimLogRepository extends JpaRepository<ClaimLogEntry, Long> {

    /** Every log entry on a sheet, oldest first. */
    List<ClaimLogEntry> findBySheetIdOrderByIdAsc(String sheetId);

    /** A claim's log entries, oldest first. */
    List<ClaimLogEntry> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);
}
