package net.officefloor.hq.app.claim;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first. */
    List<Claim> findBySheetIdOrderByIdDesc(String sheetId);

    Optional<Claim> findByIdAndSheetIdAndPersonId(Long id, String sheetId, Long personId);

    /** Each person's claimed on the sheet: rows of (person id, sum of amounts) over the claims in the statuses. */
    @Query("select c.personId, sum(c.amount) from Claim c where c.sheetId = :sheetId and c.status in :statuses"
            + " group by c.personId")
    List<Object[]> claimedByPerson(String sheetId, Collection<ClaimStatus> statuses);
}
