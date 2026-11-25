package net.officefloor.hq.app.rate;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RateRepository extends JpaRepository<Rate, Long> {

    /** The sheet's rates, by grade, then by from-date (the one with none first). */
    @Query("select r from Rate r where r.sheetId = :sheetId order by r.grade asc, r.from asc nulls first")
    List<Rate> listBySheet(String sheetId);

    /** The grade's rate with no from-date. */
    Optional<Rate> findBySheetIdAndGradeAndFromIsNull(String sheetId, String grade);

    Optional<Rate> findBySheetIdAndGradeAndFrom(String sheetId, String grade, LocalDate from);

    /** The grade's rates, latest from-date first, the one with none last. */
    @Query("select r from Rate r where r.sheetId = :sheetId and r.grade = :grade order by r.from desc nulls last")
    List<Rate> listByGrade(String sheetId, String grade);

    /**
     * The grade's rate in force on {@code date}: the one with the latest from-date on or before it,
     * else the one with none; none when that rate's to-date is before the date.
     */
    default Optional<Rate> inForce(String sheetId, String grade, LocalDate date) {
        return listByGrade(sheetId, grade).stream()
                .filter(r -> r.getFrom() == null || !r.getFrom().isAfter(date))
                .findFirst()
                .filter(r -> r.appliesThrough(date));
    }
}
