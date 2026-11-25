package net.officefloor.hq.app.rate;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateVersionRepository extends JpaRepository<RateVersion, Long> {

    /** The sheet's older rate versions, newest first. */
    List<RateVersion> findBySheetIdOrderByVersionNoDescIdDesc(String sheetId);

    /** The grade's older versions for exactly this from-date (null: the one with none), newest first. */
    @org.springframework.data.jpa.repository.Query("select v from RateVersion v where v.sheetId = :sheetId"
            + " and v.grade = :grade and (v.fromDate = :fromDate or (v.fromDate is null and :fromDate is null))"
            + " order by v.versionNo desc, v.id desc")
    List<RateVersion> findExact(String sheetId, String grade, java.time.LocalDate fromDate);
}
