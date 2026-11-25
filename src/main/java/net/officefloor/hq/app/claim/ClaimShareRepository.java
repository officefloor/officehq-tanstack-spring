package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimShareRepository extends JpaRepository<ClaimShare, Long> {

    List<ClaimShare> findBySheetIdOrderByIdAsc(String sheetId);

    List<ClaimShare> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);
}
