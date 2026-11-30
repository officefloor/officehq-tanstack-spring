package net.officefloor.hq.app.claim;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first. */
    List<Claim> findBySheetIdOrderByIdDesc(String sheetId);

    /** A person's claims on the sheet. */
    List<Claim> findBySheetIdAndPersonIdOrderByIdDesc(String sheetId, Long personId);

    /** The sheet's claims as listed: newest first (a reassigned claim counts as new when it moved). */
    List<Claim> findBySheetIdOrderByListOrderDescIdDesc(String sheetId);

    /** The next place in the claim list: higher than any claim added or moved so far. */
    @Query(value = "SELECT NEXT VALUE FOR claim_list_seq", nativeQuery = true)
    Long nextListOrder();

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);
}
