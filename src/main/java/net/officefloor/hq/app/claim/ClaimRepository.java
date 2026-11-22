package net.officefloor.hq.app.claim;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first. */
    List<Claim> findBySheetIdOrderByIdDesc(String sheetId);

    /** The person's claims on the sheet. */
    List<Claim> findBySheetIdAndPersonId(String sheetId, Long personId);

    /** Whether the person has a claim with the number in the status. */
    boolean existsBySheetIdAndPersonIdAndNumberAndStatus(String sheetId, Long personId, String number,
            ClaimStatus status);

    /** The last place given out in a numbering series of the sheet; null before the first. */
    @Query("select max(c.numberSeq) from Claim c where c.sheetId = :sheetId and c.numberSeries = :series")
    Integer lastInSeries(String sheetId, String series);

    Optional<Claim> findByIdAndSheetIdAndPersonId(Long id, String sheetId, Long personId);

    /** Each person's claimed on the sheet: rows of (person id, sum of amounts) over the claims in the statuses. */
    /** Each person's claimed on the sheet: rows of (person id, sum of amounts) over the claims in the
     *  statuses, leaving out the OPEN claims of a person on hold. */
    @Query("select c.personId, sum(c.amount) from Claim c, Person p where p.id = c.personId"
            + " and c.sheetId = :sheetId and c.status in :statuses"
            + " and (p.held = false or c.status <> net.officefloor.hq.app.claim.ClaimStatus.OPEN)"
            + " group by c.personId")
    List<Object[]> claimedByPerson(String sheetId, Collection<ClaimStatus> statuses);
}
