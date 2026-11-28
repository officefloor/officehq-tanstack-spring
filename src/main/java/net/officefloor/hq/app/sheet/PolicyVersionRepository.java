package net.officefloor.hq.app.sheet;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PolicyVersionRepository extends JpaRepository<PolicyVersion, Long> {

    List<PolicyVersion> findBySheetIdOrderByNumberAsc(String sheetId);

    long countBySheetId(String sheetId);

    /** The dates of all the sheet's claims: each claim's policy version is the one in force on its date. */
    @Query("select c.date from Claim c where c.sheetId = :sheetId")
    List<LocalDate> claimDates(@Param("sheetId") String sheetId);
}
