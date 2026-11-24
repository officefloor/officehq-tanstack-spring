package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimLogRepository extends JpaRepository<ClaimLog, Long> {

    /** The sheet's claim log entries, oldest first. */
    List<ClaimLog> findBySheetIdOrderByIdAsc(String sheetId);

    /** A claim's log entries, oldest first. */
    List<ClaimLog> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);

    /** Moves the claims' log entries to another sheet. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = false)
    @org.springframework.data.jpa.repository.Query("update ClaimLog l set l.sheetId = ?2 where l.claimId in ?1")
    int moveToSheet(java.util.Collection<Long> claimIds, String sheetId);
}
