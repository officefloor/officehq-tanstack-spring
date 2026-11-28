package net.officefloor.hq.app.claim;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The claims on a sheet, newest first. */
    List<Claim> findBySheetIdOrderByIdDesc(String sheetId);

    /** The claims on a sheet as they are listed, newest first (a moved claim by its list rank). */
    @Query("select c from Claim c where c.sheetId = :sheetId order by coalesce(c.listRank, c.id) desc, c.id desc")
    List<Claim> findListedBySheetId(@Param("sheetId") String sheetId);

    /** The highest list rank on a sheet (a claim not moved ranks by its id); none for a sheet with no claims. */
    @Query("select max(coalesce(c.listRank, c.id)) from Claim c where c.sheetId = :sheetId")
    Long maxListRank(@Param("sheetId") String sheetId);

    /** A person's claims on a sheet, newest first. */
    List<Claim> findBySheetIdAndPersonIdOrderByIdDesc(String sheetId, Long personId);

    /** The claim of a person on a sheet with a number. */
    Optional<Claim> findBySheetIdAndPersonIdAndNumber(String sheetId, Long personId, String number);

    /** Whether a claim on a sheet, other than {@code exceptId} (none: any), carries a reference, regardless of case. */
    @Query("select count(c) > 0 from Claim c where c.sheetId = :sheetId and lower(c.ref) = lower(:ref)"
            + " and (:exceptId is null or c.id <> :exceptId)")
    boolean refUsed(@Param("sheetId") String sheetId, @Param("ref") String ref, @Param("exceptId") Long exceptId);

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);

    /** The claim, locked for update until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Claim> findWithLockByIdAndSheetId(Long id, String sheetId);

    /** Release every claim editor held open on a sheet. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Claim c set c.lockedBy = null where c.sheetId = :sheetId and c.lockedBy is not null")
    int unlockAll(@Param("sheetId") String sheetId);

    /** Give a claim the added number of another (a cloned claim keeps its original's). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE claim SET added_seq = :seq WHERE id = :id", nativeQuery = true)
    void setAddedSeq(@Param("id") Long id, @Param("seq") Long seq);

    /** The next number a claim added now would be beyond: every claim added so far has one at most this. */
    @Query(value = "SELECT NEXT VALUE FOR claim_added_seq", nativeQuery = true)
    Long nextAddedSeq();
}
