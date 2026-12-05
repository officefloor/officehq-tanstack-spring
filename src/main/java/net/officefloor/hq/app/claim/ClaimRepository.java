package net.officefloor.hq.app.claim;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The highest id any claim in the store (on any sheet) has; 0 when there is none. */
    @Query("select coalesce(max(c.id), 0) from Claim c")
    long maxId();

    /** The sheet's claims, newest first. */
    List<Claim> findBySheetIdOrderByIdDesc(String sheetId);

    /** The sheet's claims as listed: newest (highest list order) first. */
    @Query("select c from Claim c where c.sheetId = :sheetId order by c.listOrder desc nulls last, c.id desc")
    List<Claim> listBySheetId(String sheetId);

    /** The next place in the claims' list order. */
    @Query(value = "select next value for claim_list_seq", nativeQuery = true)
    long nextListOrder();

    /** A person's claims on the sheet, locked until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Claim c where c.sheetId = :sheetId and c.personId = :personId order by c.id")
    List<Claim> lockBySheetIdAndPersonId(String sheetId, Long personId);

    /** A person's claim by its number on the sheet. */
    Optional<Claim> findBySheetIdAndPersonIdAndNumber(String sheetId, Long personId, String number);

    /** The last place taken in a per-period numbering sequence on the sheet; null when none yet. */
    @Query("select max(c.numberSeqN) from Claim c where c.sheetId = :sheetId and c.numberSeq = :seq")
    Long lastInSequence(String sheetId, String seq);

    /** The last place taken in a sequence on any of these sheets; null when none yet. */
    @Query("select max(c.numberSeqN) from Claim c where c.sheetId in :sheetIds and c.numberSeq = :seq")
    Long lastInSequenceAcross(java.util.Collection<String> sheetIds, String seq);

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);

    /** The claim, locked until the transaction ends, so two changes to it (a status move, an edit) run one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Claim c where c.id = :id and c.sheetId = :sheetId")
    Optional<Claim> lockByIdAndSheetId(Long id, String sheetId);

    /** Release every claim lock on the sheet. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Claim c set c.lockedBy = null where c.sheetId = :sheetId and c.lockedBy is not null")
    int releaseLocks(String sheetId);

    /** The claims on the sheet this user holds locked. */
    @Query("select c from Claim c where c.sheetId = :sheetId and c.lockedBy = :user")
    List<Claim> findBySheetIdAndLockedBy(String sheetId, String user);

    /** Whether a claim on the sheet other than {@code exceptId} carries this reference key. */
    @Query("select count(c) > 0 from Claim c where c.sheetId = :sheetId and c.refKey = :refKey and (:exceptId is null or c.id <> :exceptId)")
    boolean refTaken(String sheetId, String refKey, Long exceptId);
}
