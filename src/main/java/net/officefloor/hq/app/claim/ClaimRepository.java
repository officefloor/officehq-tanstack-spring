package net.officefloor.hq.app.claim;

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

    /** The sheet's claims as listed: newest first by list order (a reassigned claim is listed as
     *  its new person's newest). */
    List<Claim> findBySheetIdOrderByListOrderDesc(String sheetId);

    /** The highest list order of the sheet's claims; 0 with none. */
    /** The highest claim id on any sheet (0: none): every claim added later has a higher one. */
    @Query("select coalesce(max(c.id), 0) from Claim c")
    long maxId();

    @Query("select coalesce(max(c.listOrder), 0) from Claim c where c.sheetId = ?1")
    long maxListOrder(String sheetId);

    /** A person's claims, newest first. */
    List<Claim> findBySheetIdAndPersonIdOrderByIdDesc(String sheetId, Long personId);

    /** Whether a claim on the sheet carries the reference, ignoring case. */
    boolean existsBySheetIdAndRefIgnoreCase(String sheetId, String ref);

    /** Whether any of the sheet's claims, in any status, is due by a day from..to (both inclusive):
     *  whether a claim belongs to the period of those dates. */
    boolean existsBySheetIdAndDueByBetween(String sheetId, java.time.LocalDate from, java.time.LocalDate to);

    /** Whether a claim on the sheet other than {@code id} carries the reference, ignoring case. */
    boolean existsBySheetIdAndRefIgnoreCaseAndIdNot(String sheetId, String ref, Long id);

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);

    /** The claim, locked until the transaction ends, so two status changes cannot both pass the check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Claim c where c.id = ?1 and c.sheetId = ?2")
    Optional<Claim> findForUpdate(Long id, String sheetId);

    /** Releases every claim lock on the sheet. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Claim c set c.lockedBy = null where c.sheetId = ?1 and c.lockedBy is not null")
    int releaseLocks(String sheetId);

    /** Releases the locks the user holds on the person's other claims (one editor per person's form). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Claim c set c.lockedBy = null where c.sheetId = ?1 and c.personId = ?2 and c.lockedBy = ?3 and c.id <> ?4")
    int releaseOtherLocks(String sheetId, Long personId, String user, Long keepId);

    /** How many of the person's claims in the statuses are due by a day from..to (both inclusive). */
    @Query("select count(c) from Claim c where c.sheetId = ?1 and c.personId = ?2 and c.status in ?3"
            + " and c.dueBy >= ?4 and c.dueBy <= ?5")
    long countDueBetween(String sheetId, Long personId, java.util.Collection<ClaimStatus> statuses,
            java.time.LocalDate from, java.time.LocalDate to);

    /** How many of the person's claims are in the statuses. */
    long countBySheetIdAndPersonIdAndStatusIn(String sheetId, Long personId, java.util.Collection<ClaimStatus> statuses);
}
