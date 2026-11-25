package net.officefloor.hq.app.claim;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first: the latest added, or moved to its person, first. */
    List<Claim> findBySheetIdOrderByListedDescIdDesc(String sheetId);

    /** A person's claims on the sheet, oldest first. */
    List<Claim> findBySheetIdAndPersonIdOrderByIdAsc(String sheetId, Long personId);

    /** The sheet's claims carrying this external reference, compared without regard to case. */
    List<Claim> findBySheetIdAndRefIgnoreCase(String sheetId, String ref);

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);

    /** The next place in the list: later than every claim added or moved so far. */
    @Query(value = "SELECT NEXT VALUE FOR claim_listed_seq", nativeQuery = true)
    long nextListed();

    /** Releases every claim lock on the sheet (its today changed), or every one held by a user. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Claim c SET c.lockedBy = null WHERE c.sheetId = :sheetId AND c.lockedBy IS NOT NULL")
    int unlockAll(String sheetId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Claim c SET c.lockedBy = null WHERE c.sheetId = :sheetId AND c.lockedBy = :user AND c.id <> :keep")
    int unlockHeldBy(String sheetId, String user, Long keep);
}
