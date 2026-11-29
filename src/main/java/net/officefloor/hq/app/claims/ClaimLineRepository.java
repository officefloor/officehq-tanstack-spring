package net.officefloor.hq.app.claims;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimLineRepository extends JpaRepository<ClaimLine, Long> {

    /** The sheet's claim lines, oldest first. */
    List<ClaimLine> findBySheetIdOrderByIdAsc(String sheetId);

    /** A claim's lines, oldest first. */
    List<ClaimLine> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);
}
