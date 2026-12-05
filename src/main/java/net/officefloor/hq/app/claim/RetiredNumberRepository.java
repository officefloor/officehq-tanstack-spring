package net.officefloor.hq.app.claim;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RetiredNumberRepository extends JpaRepository<RetiredNumber, Long> {

    /** The last place given up in a per-period numbering sequence on the sheet; null when none. */
    @Query("select max(r.numberSeqN) from RetiredNumber r where r.sheetId = :sheetId and r.numberSeq = :seq")
    Long lastInSequence(String sheetId, String seq);

    /** The last place given up in a sequence on any of these sheets; null when none. */
    @Query("select max(r.numberSeqN) from RetiredNumber r where r.sheetId in :sheetIds and r.numberSeq = :seq")
    Long lastInSequenceAcross(java.util.Collection<String> sheetIds, String seq);
}
