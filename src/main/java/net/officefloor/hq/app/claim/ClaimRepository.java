package net.officefloor.hq.app.claim;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first: the latest added, or moved to its person, first. */
    List<Claim> findBySheetIdOrderByListedDescIdDesc(String sheetId);

    /** A person's claims on the sheet, oldest first. */
    List<Claim> findBySheetIdAndPersonIdOrderByIdAsc(String sheetId, Long personId);

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);

    /** The next place in the list: later than every claim added or moved so far. */
    @Query(value = "SELECT NEXT VALUE FOR claim_listed_seq", nativeQuery = true)
    long nextListed();
}
