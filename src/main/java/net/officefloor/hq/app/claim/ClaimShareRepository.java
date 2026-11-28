package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimShareRepository extends JpaRepository<ClaimShare, Long> {

    /** Every share on a sheet, in the order added. */
    List<ClaimShare> findBySheetIdOrderByIdAsc(String sheetId);

    /** A claim's shares, in the order added. */
    List<ClaimShare> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);
}
