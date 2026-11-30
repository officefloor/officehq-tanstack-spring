package net.officefloor.hq.app.rate;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateRepository extends JpaRepository<Rate, Long> {

    /** The sheet's rates, by grade. */
    List<Rate> findBySheetIdOrderByGradeAsc(String sheetId);

    /** The grade's rates on the sheet. */
    List<Rate> findBySheetIdAndGrade(String sheetId, String grade);

    /** The grade's rate on the sheet with exactly this from-date (null: from the beginning of time). */
    default Optional<Rate> findExact(String sheetId, String grade, LocalDate from) {
        return findBySheetIdAndGrade(sheetId, grade).stream()
                .filter(r -> Objects.equals(r.getFrom(), from))
                .findFirst();
    }

    /** The grade's rate in force on the date: the latest from-date on or before it; none when the
     *  date is before every rate the grade has, or after that rate's to-date. */
    default Optional<Rate> findInForce(String sheetId, String grade, LocalDate date) {
        return findInForce(sheetId, grade, date, null);
    }

    /** The grade's rate in force on the date for a claim with this added mark (null: any claim),
     *  leaving out forward-only rates saved after the claim was added (see {@link Rate#appliesToClaim}). */
    default Optional<Rate> findInForce(String sheetId, String grade, LocalDate date, Long addedMark) {
        return findLatest(sheetId, grade, date, addedMark).filter(r -> !r.endedBy(date));
    }

    /** The grade's rate with the latest from-date on or before the date, whether or not it has ended
     *  by then; none when the date is before every rate the grade has. */
    default Optional<Rate> findLatest(String sheetId, String grade, LocalDate date) {
        return findLatest(sheetId, grade, date, null);
    }

    /** As {@link #findLatest(String, String, LocalDate)} for a claim with this added mark (null: any claim). */
    default Optional<Rate> findLatest(String sheetId, String grade, LocalDate date, Long addedMark) {
        return findBySheetIdAndGrade(sheetId, grade).stream()
                .filter(r -> r.appliesOn(date))
                .filter(r -> r.appliesToClaim(addedMark))
                .max(Comparator.comparing(Rate::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())));
    }
}
