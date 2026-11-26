package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimLineRepository extends JpaRepository<ClaimLine, Long> {

    /** Every claim line on the sheet, in the order they were added. */
    List<ClaimLine> findBySheetIdOrderByIdAsc(String sheetId);

    /** One claim's lines, in the order they were added. */
    List<ClaimLine> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);
}
