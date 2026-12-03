package net.officefloor.hq.app.claims;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ClaimCommentRepository extends JpaRepository<ClaimComment, Long> {

    /** The sheet's comments, oldest first. */
    List<ClaimComment> findBySheetIdOrderByIdAsc(String sheetId);

    /** The claim's comments, oldest first. */
    List<ClaimComment> findByClaimIdOrderByIdAsc(Long claimId);

    /** Moves the claims' comments to another sheet (the claims were transferred there). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ClaimComment c set c.sheetId = :sheetId where c.claimId in :claimIds")
    int moveToSheet(String sheetId, java.util.Collection<Long> claimIds);
}
