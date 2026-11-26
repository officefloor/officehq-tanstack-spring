package net.officefloor.hq.app.rate;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RateRepository extends JpaRepository<Rate, Long> {

    /** The sheet's rates, by grade, then by from-date (one with no from-date first). */
    List<Rate> findBySheetIdOrderByGradeAscFromDateAsc(String sheetId);

    List<Rate> findBySheetIdAndGrade(String sheetId, String grade);

    /** A stamp for a forward-only rate being saved, ordered with the stamps claims take when added. */
    @Query(value = "SELECT NEXT VALUE FOR rate_claim_seq", nativeQuery = true)
    long nextForwardAfter();

    Optional<Rate> findBySheetIdAndGradeAndFromDate(String sheetId, String grade, LocalDate fromDate);

    Optional<Rate> findBySheetIdAndGradeAndFromDateIsNull(String sheetId, String grade);

    /** The grade's rate with exactly this from-date (null: the one with no from-date). */
    default Optional<Rate> findExact(String sheetId, String grade, LocalDate fromDate) {
        return fromDate == null
                ? findBySheetIdAndGradeAndFromDateIsNull(sheetId, grade)
                : findBySheetIdAndGradeAndFromDate(sheetId, grade, fromDate);
    }

    /**
     * The grade's rate in force on the date: the one whose from-date is the latest on or before it,
     * a rate with no from-date applying from the beginning of time. Empty when none applies, or when
     * that rate's to-date is before the date.
     */
    default Optional<Rate> findInForce(String sheetId, String grade, LocalDate date) {
        return findBySheetIdAndGrade(sheetId, grade).stream()
                .filter(r -> r.getFromDate() == null || !r.getFromDate().isAfter(date))
                .max(Comparator.comparing(Rate::getFromDate, Comparator.nullsFirst(Comparator.naturalOrder())))
                .filter(r -> r.getToDate() == null || !r.getToDate().isBefore(date));
    }
}
