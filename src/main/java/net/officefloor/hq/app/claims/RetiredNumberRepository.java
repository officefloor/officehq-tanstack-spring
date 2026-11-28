package net.officefloor.hq.app.claims;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RetiredNumberRepository extends JpaRepository<RetiredNumber, Long> {

    /** The last retired place in one of the sheet's period-numbering sequences; null when none. */
    @Query("select max(r.numberInSeq) from RetiredNumber r where r.sheetId = :sheetId and r.numberSeq = :seq")
    Integer lastInSequence(@Param("sheetId") String sheetId, @Param("seq") String seq);
}
