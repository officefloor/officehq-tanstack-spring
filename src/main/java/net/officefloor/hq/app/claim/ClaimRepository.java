package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first. */
    List<Claim> findBySheetIdOrderByIdDesc(String sheetId);

    Optional<Claim> findByIdAndSheetIdAndPersonId(Long id, String sheetId, Long personId);

    /** Each person's claimed on the sheet: rows of (person id, sum of amounts). */
    @Query("select c.personId, sum(c.amount) from Claim c where c.sheetId = :sheetId group by c.personId")
    List<Object[]> claimedByPerson(String sheetId);
}
