package net.officefloor.hq.app.claims;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first. */
    List<Claim> findBySheetIdOrderByIdDesc(String sheetId);

    /** The sheet's claims as listed: newest first (a claim moved to another person counts as newest when moved). */
    List<Claim> findBySheetIdOrderByListedDesc(String sheetId);

    /** The next listing key, taken by a claim moved to another person. */
    /** The next place in the order claims are added and forward-only rates saved. */
    @Query(value = "select next value for added_seq", nativeQuery = true)
    long nextAddedSeq();

    @Query(value = "select next value for claim_listed_seq", nativeQuery = true)
    long nextListed();

    /** A person's claims on the sheet, oldest first. */
    List<Claim> findBySheetIdAndPersonIdOrderByIdAsc(String sheetId, Long personId);

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);

    /** The sheet's claim carrying the reference with the given key (references are unique on a sheet, ignoring case). */
    Optional<Claim> findFirstBySheetIdAndRefKey(String sheetId, String refKey);

    /** The sheet's claim with the given number (numbers are unique on a sheet). */
    Optional<Claim> findFirstBySheetIdAndNumber(String sheetId, String number);

    /** The last place given out in one of the sheet's period-numbering sequences; null when none yet. */
    @Query("select max(c.numberInSeq) from Claim c where c.sheetId = :sheetId and c.numberSeq = :seq")
    Integer lastInSequence(@Param("sheetId") String sheetId, @Param("seq") String seq);

    /** Release every edit lock on the sheet that was not taken on {@code today}. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("update Claim c set c.lockedBy = null, c.lockedOn = null where c.sheetId = :sheetId and c.lockedBy is not null and (c.lockedOn is null or c.lockedOn <> :today)")
    int releaseLocksNotOn(@Param("sheetId") String sheetId, @Param("today") java.time.LocalDate today);
}
