package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimCommentRepository extends JpaRepository<ClaimComment, Long> {

    List<ClaimComment> findBySheetIdOrderByIdAsc(String sheetId);

    List<ClaimComment> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);
}
