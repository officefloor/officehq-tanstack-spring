package net.officefloor.hq.app.rate;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateVersionRepository extends JpaRepository<RateVersion, Long> {

    /** The sheet's older rate versions, by grade, from-date then version. */
    List<RateVersion> findBySheetIdOrderByGradeAscFromAscVersionAsc(String sheetId);

    /** The older versions of one grade's rates on the sheet, by from-date then version. */
    List<RateVersion> findBySheetIdAndGradeOrderByVersionAsc(String sheetId, String grade);
}
