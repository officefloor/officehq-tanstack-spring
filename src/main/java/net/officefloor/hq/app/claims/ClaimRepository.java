package net.officefloor.hq.app.claims;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first. */
    List<Claim> findBySheetIdOrderByIdDesc(String sheetId);

    /** The sheet's claims as listed: newest (last listed) first. */
    List<Claim> findBySheetIdOrderByListedDescIdDesc(String sheetId);

    /** The last place taken in the sheet's list (0 when none yet). */
    @Query("select coalesce(max(c.listed), 0) from Claim c where c.sheetId = :sheetId")
    long lastListed(String sheetId);

    /** The person's claims, oldest first. */
    List<Claim> findBySheetIdAndPersonIdOrderByIdAsc(String sheetId, Long personId);

    /** The claims of the person with this number (one, unless none). */
    List<Claim> findBySheetIdAndPersonIdAndNumber(String sheetId, Long personId, String number);

    /** The last place taken in the sheet's numbering series (0 when none yet). */
    @Query("select coalesce(max(c.numberSeq), 0) from Claim c where c.sheetId = :sheetId and c.numberSeries = :series")
    long lastInSeries(String sheetId, String series);

    /** Whether a claim on the sheet, other than {@code exceptId} (null: none), has the reference, regardless of case. */
    @Query("select count(c) > 0 from Claim c where c.sheetId = :sheetId and lower(c.ref) = lower(:ref)"
            + " and (:exceptId is null or c.id <> :exceptId)")
    boolean refTaken(String sheetId, String ref, Long exceptId);

    /** The highest claim id given so far, on any sheet (0 when none yet): a claim added later has a higher one. */
    @Query("select coalesce(max(c.id), 0) from Claim c")
    long lastId();

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);

    /** The claim, locked until the transaction ends, so two status changes cannot both pass. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Claim c where c.id = :id and c.sheetId = :sheetId")
    Optional<Claim> lockByIdAndSheetId(Long id, String sheetId);

    /** Releases every claim's edit lock on the sheet (its today has changed). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Claim c set c.lockedBy = null, c.lockedOn = null where c.sheetId = :sheetId and c.lockedBy is not null")
    int unlockAll(String sheetId);
}
