package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimLogRepository extends JpaRepository<ClaimLog, Long> {

    /** The sheet's claim log entries, oldest first. */
    List<ClaimLog> findBySheetIdOrderByIdAsc(String sheetId);

    /** A claim's log entries, oldest first. */
    List<ClaimLog> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);
}
