package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimLineRepository extends JpaRepository<ClaimLine, Long> {

    List<ClaimLine> findBySheetIdOrderByIdAsc(String sheetId);

    List<ClaimLine> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);
}
