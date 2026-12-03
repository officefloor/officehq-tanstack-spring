package net.officefloor.hq.app.claims;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ClaimLogRepository extends JpaRepository<ClaimLogEntry, Long> {

    /** The sheet's log entries, oldest first. */
    List<ClaimLogEntry> findBySheetIdOrderByIdAsc(String sheetId);

    /** The claim's log entries, oldest first. */
    List<ClaimLogEntry> findByClaimIdOrderByIdAsc(Long claimId);

    /** Moves the claims' log entries to another sheet (the claims were transferred there). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ClaimLogEntry e set e.sheetId = :sheetId where e.claimId in :claimIds")
    int moveToSheet(String sheetId, java.util.Collection<Long> claimIds);
}
