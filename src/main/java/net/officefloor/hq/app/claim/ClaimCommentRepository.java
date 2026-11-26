package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimCommentRepository extends JpaRepository<ClaimComment, Long> {

    /** Every comment on the sheet, oldest first. */
    List<ClaimComment> findBySheetIdOrderByIdAsc(String sheetId);

    /** One claim's comments, oldest first. */
    List<ClaimComment> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);
}
