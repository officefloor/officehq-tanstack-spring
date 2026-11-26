package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimShareRepository extends JpaRepository<ClaimShare, Long> {

    /** Every share of the sheet's claims, in the order shared. */
    List<ClaimShare> findBySheetIdOrderByIdAsc(String sheetId);

    /** A claim's shares, in the order shared. */
    List<ClaimShare> findByClaimIdOrderByIdAsc(Long claimId);

    /** The shares a person holds, in the order shared. */
    List<ClaimShare> findByPersonIdOrderByIdAsc(Long personId);
}
