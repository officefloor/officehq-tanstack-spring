package net.officefloor.hq.app.claim;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RetiredNumberRepository extends JpaRepository<RetiredNumber, Long> {

    /** The highest place retired from a numbering series of the sheet; null when none. */
    @Query("select max(r.seq) from RetiredNumber r where r.sheetId = :sheetId and r.series = :series")
    Integer lastInSeries(String sheetId, String series);
}
