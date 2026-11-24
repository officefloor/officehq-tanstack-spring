package net.officefloor.hq.app.rate;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RateRepository extends JpaRepository<Rate, Long> {

    /** The sheet's rates, by grade, the one with no from-date first, then by from-date. */
    @Query("select r from Rate r where r.sheetId = :sheetId order by r.grade asc, r.fromDate asc nulls first")
    List<Rate> findBySheetIdOrdered(String sheetId);

    /** The grade's rate with exactly this from-date (null: the one with none). */
    @Query("select r from Rate r where r.sheetId = :sheetId and r.grade = :grade"
            + " and (r.fromDate = :fromDate or (r.fromDate is null and :fromDate is null))")
    Optional<Rate> findExact(String sheetId, String grade, LocalDate fromDate);

    /** The grade's rates that could apply on the date: no from-date, or one on or before it. */
    @Query("select r from Rate r where r.sheetId = :sheetId and r.grade = :grade"
            + " and (r.fromDate is null or r.fromDate <= :date) order by r.fromDate desc nulls last")
    List<Rate> findApplicable(String sheetId, String grade, LocalDate date);

    /** The grade's rate in force on the date: the latest from-date on or before it, unless that rate's
     *  to-date is before the date; empty when none. */
    default Optional<Rate> findInForce(String sheetId, String grade, LocalDate date) {
        return findApplicable(sheetId, grade, date).stream().findFirst().filter(r -> !r.endedBefore(date));
    }
}
