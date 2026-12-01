package net.officefloor.hq.app.claims;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RetiredNumberRepository extends JpaRepository<RetiredNumber, Long> {

    /** The last place given up in the sheet's numbering series (0 when none). */
    @Query("select coalesce(max(r.seq), 0) from RetiredNumber r where r.sheetId = :sheetId and r.series = :series")
    long lastInSeries(String sheetId, String series);
}
