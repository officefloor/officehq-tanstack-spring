package net.officefloor.hq.app.rate;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateRepository extends JpaRepository<Rate, Long> {

    /** The rates on a sheet, by grade then from-date. */
    List<Rate> findBySheetIdOrderByGradeAscFromDateAsc(String sheetId);

    /** Every rate a grade has on a sheet. */
    List<Rate> findBySheetIdAndGrade(String sheetId, String grade);

    Optional<Rate> findBySheetIdAndGradeAndFromDate(String sheetId, String grade, java.time.LocalDate fromDate);

    Optional<Rate> findBySheetIdAndGradeAndFromDateIsNull(String sheetId, String grade);
}
