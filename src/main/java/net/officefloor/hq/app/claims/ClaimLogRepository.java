package net.officefloor.hq.app.claims;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimLogRepository extends JpaRepository<ClaimLogEntry, Long> {

    /** The sheet's log entries, oldest first. */
    List<ClaimLogEntry> findBySheetIdOrderByIdAsc(String sheetId);

    /** The claim's log entries, oldest first. */
    List<ClaimLogEntry> findByClaimIdOrderByIdAsc(Long claimId);
}
