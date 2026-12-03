package net.officefloor.hq.app.claims;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ClaimLineRepository extends JpaRepository<ClaimLine, Long> {

    /** The sheet's claim lines, in the order added. */
    List<ClaimLine> findBySheetIdOrderByIdAsc(String sheetId);

    /** The claim's lines, in the order added. */
    List<ClaimLine> findByClaimIdOrderByIdAsc(Long claimId);

    /** Whether the claim has any line. */
    boolean existsByClaimId(Long claimId);

    /** Moves the claims' lines to another sheet (the claims were transferred there). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ClaimLine l set l.sheetId = :sheetId where l.claimId in :claimIds")
    int moveToSheet(String sheetId, java.util.Collection<Long> claimIds);
}
