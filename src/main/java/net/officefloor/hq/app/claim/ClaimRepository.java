package net.officefloor.hq.app.claim;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /** The claim on the sheet carrying the reference key, if any. */
    Optional<Claim> findFirstBySheetIdAndRefKey(String sheetId, String refKey);

    /** The highest mark of any claim added so far, across the store (0 when none): see
     *  {@link Claim#getAddedMark}. */
    @Query(value = "SELECT COALESCE(MAX(COALESCE(added_mark, id)), 0) FROM claim", nativeQuery = true)
    Long lastAddedMark();

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);

    /** The user's locks on a person's claims (an editor they hold open). */
    List<Claim> findBySheetIdAndPersonIdAndLockedBy(String sheetId, Long personId, String lockedBy);

    /** Release every lock on the sheet's claims (every editor held open). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Claim c set c.lockedBy = null where c.sheetId = :sheetId and c.lockedBy is not null")
    int releaseLocks(@Param("sheetId") String sheetId);
}
