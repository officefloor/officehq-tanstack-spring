package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimShareRepository extends JpaRepository<ClaimShare, Long> {

    /** Every share on the sheet, in the order given. */
    List<ClaimShare> findBySheetIdOrderByIdAsc(String sheetId);

    /** One claim's shares, in the order given. */
    List<ClaimShare> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);

    /** Remove the person's share of the claim, if they hold one. */
    void deleteBySheetIdAndClaimIdAndPersonId(String sheetId, Long claimId, Long personId);
}
