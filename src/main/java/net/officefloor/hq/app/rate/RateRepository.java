package net.officefloor.hq.app.rate;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateRepository extends JpaRepository<Rate, Long> {

    /** The sheet's rates, by grade then from-date (a rate with no from-date first). */
    List<Rate> findBySheetIdOrderByGradeAscFromAscIdAsc(String sheetId);

    /** The sheet's rates for one grade. */
    List<Rate> findBySheetIdAndGrade(String sheetId, String grade);

    /** The grade's rate from a date. */
    Optional<Rate> findBySheetIdAndGradeAndFrom(String sheetId, String grade, LocalDate from);

    /** The grade's rate with no from-date. */
    Optional<Rate> findBySheetIdAndGradeAndFromIsNull(String sheetId, String grade);
}
