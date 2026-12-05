package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimShareRepository extends JpaRepository<ClaimShare, Long> {

    /** The sheet's claim shares, in the order added. */
    List<ClaimShare> findBySheetIdOrderByIdAsc(String sheetId);

    /** One claim's shares, in the order added. */
    List<ClaimShare> findBySheetIdAndClaimIdOrderByIdAsc(String sheetId, Long claimId);

    /** The shares a person holds. */
    List<ClaimShare> findBySheetIdAndPersonId(String sheetId, Long personId);
}
